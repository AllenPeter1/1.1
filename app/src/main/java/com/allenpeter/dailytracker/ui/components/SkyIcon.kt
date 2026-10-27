package com.allenpeter.dailytracker.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Part of the day, from the clock hour; matches the greeting text. */
enum class DayPhase(val description: String) {
    MORNING("Sunrise with birds"),
    AFTERNOON("Sunny afternoon"),
    EVENING("Sunset, the moon coming up"),
    NIGHT("Night sky with the moon and stars");

    companion object {
        fun of(hour: Int): DayPhase = when (hour) {
            in 5..11 -> MORNING
            in 12..16 -> AFTERNOON
            in 17..20 -> EVENING
            else -> NIGHT
        }
    }
}

private val SunColor = Color(0xFFFDB022)
private val SunGlow = Color(0x55FDB022)
private val MoonColor = Color(0xFFF4F1DE)
private val HillDay = Color(0xFF7CC49A)
private val HillMorning = Color(0xFF6E9E7E)
private val HillDusk = Color(0xFF5B4B8A)
private val HillNight = Color(0xFF1E2A4A)

/**
 * A little animated sky beside the greeting: the sun rises in the morning, shines in the
 * afternoon, sets while the moon comes up in the evening, and the moon and stars glow at night.
 * The scene plays once when Home opens, then keeps a gentle loop (turning rays, twinkling stars).
 * Respects the phone's "remove animations" setting.
 */
@Composable
fun SkyIcon(hour: Int, modifier: Modifier = Modifier, size: Dp = 52.dp, minuteOfDay: Int = hour * 60) {
    // How far through its part of the day it is (0..1): the sun climbs through the morning and
    // crosses the sky through the afternoon with the real clock.
    val morningK = ((minuteOfDay - 5 * 60) / 360f).coerceIn(0f, 1f)
    val afternoonK = ((minuteOfDay - 12 * 60) / 300f).coerceIn(0f, 1f)
    val phase = DayPhase.of(hour)
    val context = LocalContext.current
    val reduceMotion = remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
            .getOrDefault(false)
    }
    val scene = remember(phase) { Animatable(if (reduceMotion) 1f else 0f) }
    LaunchedEffect(phase) {
        if (!reduceMotion) scene.animateTo(1f, tween(2200, easing = FastOutSlowInEasing))
    }
    val loop = rememberInfiniteTransition(label = "sky")
    val spin by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(24000, easing = LinearEasing)), label = "rays")
    val twinkle by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "stars")
    // Slow drift for birds (morning) and clouds (afternoon).
    val drift by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "drift")
    val p = scene.value
    val rays = if (reduceMotion) 0f else spin
    val tw = if (reduceMotion) 0.5f else twinkle
    val dr = if (reduceMotion) 0.35f else drift

    Canvas(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .semantics { contentDescription = phase.description },
    ) {
        when (phase) {
            DayPhase.MORNING -> morning(p, rays, dr, morningK)
            DayPhase.AFTERNOON -> afternoon(p, rays, dr, afternoonK)
            DayPhase.EVENING -> evening(p, tw)
            DayPhase.NIGHT -> night(p, tw)
        }
    }
}

// ---- scenes ----

/** Sunrise: a pink-and-peach dawn sky, a big orange sun peeking over the hill, birds flying past. */
private fun DrawScope.morning(p: Float, rays: Float, drift: Float, k: Float = 0.5f) {
    val top = lerp(Color(0xFF8E7CC3), Color(0xFFFF9EAA), p)
    val bottom = lerp(Color(0xFFFFB38A), Color(0xFFFFE3B8), p)
    drawRect(Brush.verticalGradient(listOf(top, bottom)))
    val w = size.width
    val horizon = size.height * 0.74f
    // The sun only half-rises — it's sunrise, not midday.
    // Early morning it just peeks over the hill; by 11 am it's well up.
    val sunY = lerp(size.height * 1.0f, lerp(size.height * 0.72f, size.height * 0.44f, k), p)
    clipRect(bottom = horizon) {
        drawCircle(Color(0x66FFD27A), w * 0.42f, Offset(w * 0.5f, sunY))
        sun(Offset(w * 0.5f, sunY), w * 0.2f, rays * 0.5f, alpha = 1f, tint = Color(0xFFFF9F43))
    }
    hill(HillMorning, horizon)
    // Two birds gliding across.
    val bx = lerp(-w * 0.25f, w * 1.2f, drift)
    bird(Offset(bx, size.height * 0.3f), w * 0.07f, p)
    bird(Offset(bx - w * 0.16f, size.height * 0.22f), w * 0.05f, p)
}

/** Afternoon: deep blue sky, the sun high in the corner with turning rays, clouds drifting by. */
private fun DrawScope.afternoon(p: Float, rays: Float, drift: Float, k: Float = 0.5f) {
    // The sky warms a little as the afternoon goes on.
    drawRect(Brush.verticalGradient(listOf(lerp(Color(0xFF3E9BFF), Color(0xFF6FA8E8), k), lerp(Color(0xFFBDE4FF), Color(0xFFFFE2C0), k))))
    val w = size.width
    val scale = 0.6f + 0.4f * p
    // Noon: high on the left; 5 pm: lower on the right.
    sun(Offset(w * lerp(0.3f, 0.78f, k), size.height * lerp(0.24f, 0.5f, k)), w * 0.17f * scale, rays, alpha = 1f)
    val c1 = ((drift + 0.15f) % 1f)
    val c2 = ((drift + 0.65f) % 1f)
    cloud(Offset(lerp(-w * 0.45f, w * 1.1f, c1), size.height * 0.55f), w * 0.09f)
    cloud(Offset(lerp(-w * 0.45f, w * 1.1f, c2), size.height * 0.38f), w * 0.065f)
    hill(HillDay, size.height * 0.82f)
}

private fun DrawScope.bird(c: Offset, span: Float, alpha: Float) {
    val path = Path().apply {
        moveTo(c.x - span, c.y)
        quadraticBezierTo(c.x - span * 0.5f, c.y - span * 0.55f, c.x, c.y)
        quadraticBezierTo(c.x + span * 0.5f, c.y - span * 0.55f, c.x + span, c.y)
    }
    drawPath(path, Color(0xFF5B3A4A).copy(alpha = alpha), style = androidx.compose.ui.graphics.drawscope.Stroke(width = span * 0.22f, cap = StrokeCap.Round))
}

private fun DrawScope.evening(p: Float, tw: Float) {
    // Sky shifts from sunset orange to dusk purple while the sun sinks and the moon rises.
    val sky = lerp(Color(0xFFFFB38A), Color(0xFF4B3F86), p)
    drawRect(sky)
    val w = size.width
    val horizon = size.height * 0.74f
    if (p > 0.45f) stars((p - 0.45f) / 0.55f, tw)
    val sunP = (p / 0.65f).coerceIn(0f, 1f)
    val sunY = lerp(size.height * 0.45f, size.height * 0.98f, sunP)
    clipRect(bottom = horizon) { sun(Offset(w * 0.38f, sunY), w * 0.17f, 0f, alpha = 1f - sunP * 0.3f, warm = true) }
    val moonP = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
    if (moonP > 0f) {
        moon(Offset(w * 0.72f, lerp(size.height * 0.62f, size.height * 0.3f, moonP)), w * 0.13f, sky, moonP)
    }
    hill(lerp(HillDay, HillDusk, p), horizon)
}

private fun DrawScope.night(p: Float, tw: Float) {
    val sky = Color(0xFF1B2547)
    drawRect(sky)
    val w = size.width
    stars(p, tw)
    moon(Offset(w * 0.6f, lerp(size.height * 0.7f, size.height * 0.36f, p)), w * 0.17f, sky, p)
    hill(HillNight, size.height * 0.8f)
}

// ---- pieces ----

private fun DrawScope.sun(c: Offset, r: Float, rays: Float, alpha: Float, warm: Boolean = false, tint: Color? = null) {
    val color = tint ?: if (warm) Color(0xFFFF8A3D) else SunColor
    drawCircle(SunGlow.copy(alpha = SunGlow.alpha * alpha), r * 1.7f, c)
    if (!warm) {
        rotate(rays, c) {
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                val from = Offset(c.x + cos(a).toFloat() * r * 1.3f, c.y + sin(a).toFloat() * r * 1.3f)
                val to = Offset(c.x + cos(a).toFloat() * r * 1.75f, c.y + sin(a).toFloat() * r * 1.75f)
                drawLine(color.copy(alpha = alpha), from, to, strokeWidth = r * 0.22f, cap = StrokeCap.Round)
            }
        }
    }
    drawCircle(color.copy(alpha = alpha), r, c)
}

/** Crescent: a full disc with a sky-coloured disc nudged over it. */
private fun DrawScope.moon(c: Offset, r: Float, sky: Color, alpha: Float) {
    drawCircle(MoonColor.copy(alpha = 0.18f * alpha), r * 1.8f, c)
    drawCircle(MoonColor.copy(alpha = alpha), r, c)
    drawCircle(sky, r * 0.86f, Offset(c.x + r * 0.45f, c.y - r * 0.25f))
}

private val StarSpots = listOf(0.15f to 0.18f, 0.32f to 0.1f, 0.85f to 0.15f, 0.22f to 0.42f, 0.9f to 0.48f, 0.48f to 0.22f, 0.7f to 0.08f)

private fun DrawScope.stars(appear: Float, tw: Float) {
    StarSpots.forEachIndexed { i, (x, y) ->
        val phase = if (i % 2 == 0) tw else 1f - tw
        val a = appear * (0.45f + 0.55f * phase)
        drawCircle(Color.White.copy(alpha = a), size.width * (0.018f + 0.01f * phase), Offset(size.width * x, size.height * y))
    }
}

private fun DrawScope.cloud(c: Offset, r: Float) {
    val white = Color.White.copy(alpha = 0.95f)
    drawCircle(white, r, c)
    drawCircle(white, r * 1.3f, Offset(c.x + r * 1.2f, c.y - r * 0.4f))
    drawCircle(white, r, Offset(c.x + r * 2.4f, c.y))
}

private fun DrawScope.hill(color: Color, top: Float) {
    val path = Path().apply {
        moveTo(0f, top + size.height * 0.04f)
        quadraticBezierTo(size.width * 0.3f, top - size.height * 0.06f, size.width * 0.6f, top + size.height * 0.02f)
        quadraticBezierTo(size.width * 0.82f, top + size.height * 0.08f, size.width, top - size.height * 0.02f)
        lineTo(size.width, size.height)
        lineTo(0f, size.height)
        close()
    }
    drawPath(path, color)
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
