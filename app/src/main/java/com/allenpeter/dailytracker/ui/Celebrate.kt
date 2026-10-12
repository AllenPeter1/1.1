package com.allenpeter.dailytracker.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateFloatAsState
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A moment worth marking: a quick "Saved" tick, or confetti when the day's tasks are all done. */
sealed interface Celebration {
    val id: Long
    data class Saved(val label: String, override val id: Long = System.nanoTime()) : Celebration
    data class AllDone(override val id: Long = System.nanoTime()) : Celebration
}

/** Call it from any screen: `LocalCelebrate.current(Celebration.Saved("Expense saved"))`. */
val LocalCelebrate = staticCompositionLocalOf<(Celebration) -> Unit> { {} }

/** Drawn above everything; never takes touches, so the app stays usable underneath. */
@Composable
fun CelebrationOverlay(celebration: Celebration?, onFinished: () -> Unit) {
    when (celebration) {
        is Celebration.Saved -> SavedTick(celebration, onFinished)
        is Celebration.AllDone -> Confetti(celebration, onFinished)
        null -> Unit
    }
}

@Composable
private fun SavedTick(c: Celebration.Saved, onFinished: () -> Unit) {
    val pop = remember(c.id) { Animatable(0f) }
    val fade = remember(c.id) { Animatable(1f) }
    LaunchedEffect(c.id) {
        pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 420f))
        delay(450)
        fade.animateTo(0f, tween(250))
        onFinished()
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .graphicsLayer {
                    alpha = fade.value
                    scaleX = 0.6f + 0.4f * pop.value
                    scaleY = 0.6f + 0.4f * pop.value
                }
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f))
                .padding(horizontal = 28.dp, vertical = 22.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(38.dp).graphicsLayer { rotationZ = (1f - pop.value) * -40f },
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(c.label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.inverseOnSurface)
        }
    }
}

private class Piece(val x: Float, val speed: Float, val drift: Float, val spin: Float, val color: Color, val w: Float, val h: Float, val delay: Float)

@Composable
private fun Confetti(c: Celebration.AllDone, onFinished: () -> Unit) {
    val palette = listOf(
        MaterialTheme.colorScheme.primary, Color(0xFF12B76A), Color(0xFFF79009), Color(0xFFEE46BC), Color(0xFF0BA5EC), Color(0xFFFDB022),
    )
    val pieces = remember(c.id) {
        val r = Random(c.id)
        List(90) {
            Piece(
                x = r.nextFloat(), speed = 0.7f + r.nextFloat() * 0.6f, drift = (r.nextFloat() - 0.5f) * 0.25f,
                spin = (r.nextFloat() - 0.5f) * 1080f, color = palette[r.nextInt(palette.size)],
                w = 6f + r.nextFloat() * 6f, h = 10f + r.nextFloat() * 8f, delay = r.nextFloat() * 0.25f,
            )
        }
    }
    val t = remember(c.id) { Animatable(0f) }
    val banner = remember(c.id) { Animatable(0f) }
    LaunchedEffect(c.id) {
        launch { banner.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 300f)) }
        t.animateTo(1f, tween(2200, easing = LinearEasing))
        onFinished()
    }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val density = this.density
            pieces.forEach { p ->
                val local = ((t.value - p.delay) / (1f - p.delay)).coerceIn(0f, 1f)
                if (local <= 0f) return@forEach
                val y = -40f + (size.height + 80f) * local * p.speed
                val x = size.width * (p.x + p.drift * local) + sin(local * 12f + p.x * 10f) * 18f
                rotate(p.spin * local, Offset(x, y)) {
                    drawRect(
                        p.color.copy(alpha = (1f - local).coerceIn(0f, 1f) * 0.95f + 0.05f),
                        topLeft = Offset(x - p.w * density / 4, y - p.h * density / 4),
                        size = Size(p.w * density / 2, p.h * density / 2),
                    )
                }
            }
        }
        Column(
            Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    scaleX = banner.value
                    scaleY = banner.value
                    alpha = (1f - ((t.value - 0.75f) / 0.25f).coerceIn(0f, 1f))
                }
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f))
                .padding(horizontal = 28.dp, vertical = 20.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("All done for today!", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.inverseOnSurface)
            Text("Every task ticked off. Nice work.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.8f))
        }
    }
}

/** Buttons and cards sink slightly while pressed, so a tap feels physical. */
fun Modifier.pressScale(interaction: MutableInteractionSource): Modifier = composed {
    val pressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.94f else 1f, spring(stiffness = 600f), label = "press")
    graphicsLayer {
        scaleX = s
        scaleY = s
    }
}
