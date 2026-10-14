package com.allenpeter.dailytracker.ui.daybook

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.allenpeter.dailytracker.ui.rememberHaptics
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

private val Gold = Color(0xFFFFC53D)
private val GoldDark = Color(0xFFE09B00)
private val PiggyTop = Color(0xFF34D399)
private val PiggyBottom = Color(0xFF0B7F57)
private val Confetti = listOf(Color(0xFFFFC53D), Color(0xFF34D399), Color(0xFF60A5FA), Color(0xFFF472B6), Color(0xFFA78BFA))

/**
 * A short "money in the bank" moment, like a payment app's sent/received animation: coins drop
 * into a piggy bank, which bounces as each one lands. When the goal is reached the piggy gets a
 * tick, a ring bursts out with confetti, and the user taps "Awesome!".
 */
@Composable
fun SavingsCelebration(title: String, subtitle: String, reached: Boolean, onDone: () -> Unit) {
    val t = remember { Animatable(0f) }
    val haptic = rememberHaptics()
    LaunchedEffect(Unit) {
        t.animateTo(1f, tween(if (reached) 2300 else 1600, easing = LinearEasing))
        if (!reached) {
            delay(650)
            onDone()
        }
    }
    LaunchedEffect(Unit) {
        delay(450)
        haptic.success()
        if (reached) {
            delay(900)
            haptic.success()
        }
    }
    val v = t.value
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.6f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { if (v > 0.7f) onDone() },
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
                    // Goal reached: a golden ring bursts out with confetti.
                    if (reached) {
                        val b = ((v - 0.58f) / 0.42f).coerceIn(0f, 1f)
                        if (b > 0f) {
                            Box(
                                Modifier
                                    .size(150.dp)
                                    .scale(1f + b * 0.85f)
                                    .alpha(1f - b)
                                    .border(5.dp, Gold, CircleShape),
                            )
                            for (i in 0 until 14) {
                                val angle = i * (360f / 14) * (Math.PI / 180).toFloat()
                                val r = 70f + b * 95f
                                Box(
                                    Modifier
                                        .offset(x = (cos(angle) * r).dp, y = (sin(angle) * r).dp)
                                        .size(if (i % 2 == 0) 10.dp else 7.dp)
                                        .rotate(b * 180f)
                                        .alpha(1f - b * 0.8f)
                                        .clip(if (i % 3 == 0) CircleShape else androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
                                        .background(Confetti[i % Confetti.size]),
                                )
                            }
                        }
                    }

                    // The piggy bank pops in, then squashes a little each time a coin lands.
                    val appear = (v / 0.18f).coerceIn(0f, 1f)
                    val pop = backOut(appear)
                    val landings = List(COINS) { coinStart(it) + COIN_FALL }
                    val bump = landings.maxOf { (1f - abs(v - it) / 0.035f).coerceIn(0f, 1f) }
                    Box(
                        Modifier
                            .size(136.dp)
                            .scale(pop * (1f - bump * 0.09f))
                            .clip(CircleShape)
                            .background(Brush.verticalGradient(listOf(PiggyTop, PiggyBottom))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Savings, contentDescription = null, tint = Color.White, modifier = Modifier.size(76.dp))
                    }
                    if (reached) {
                        val c = backOut(((v - 0.6f) / 0.15f).coerceIn(0f, 1f))
                        if (c > 0f) {
                            Box(
                                Modifier
                                    .offset(x = 48.dp, y = (-48).dp)
                                    .size(40.dp)
                                    .scale(c)
                                    .clip(CircleShape)
                                    .background(Gold),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                            }
                        }
                    }

                    // Coins dropping into the slot on top of the piggy bank.
                    for (i in 0 until COINS) {
                        val start = coinStart(i)
                        val p = ((v - start) / COIN_FALL).coerceIn(0f, 1f)
                        if (v < start || p >= 1f) continue
                        val y = -150f + p * p * 95f // falls faster as it drops
                        Box(
                            Modifier
                                .offset(x = ((i - 2) * 7).dp, y = y.dp)
                                .size(28.dp)
                                .rotate(p * 200f)
                                .scale(1f - p * 0.35f)
                                .clip(CircleShape)
                                .background(Brush.radialGradient(listOf(Gold, GoldDark)))
                                .border(2.dp, Color(0xFFFFE08A), CircleShape),
                        )
                    }
                }
                val textIn = ((v - 0.3f) / 0.3f).coerceIn(0f, 1f)
                Text(
                    title,
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.alpha(textIn),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    subtitle,
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.alpha(textIn),
                )
                if (reached) {
                    Spacer(Modifier.height(20.dp))
                    Button(
                        onClick = onDone,
                        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Color(0xFF3B2A00)),
                        modifier = Modifier.alpha(((v - 0.7f) / 0.2f).coerceIn(0f, 1f)),
                    ) { Text("Awesome!", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

private const val COINS = 5
private const val COIN_FALL = 0.14f
private fun coinStart(i: Int) = 0.12f + i * 0.075f

/** Overshoots a little, then settles — a playful "pop". */
private fun backOut(x: Float): Float {
    val c1 = 1.70158f
    val c3 = c1 + 1f
    val y = x - 1f
    return 1f + c3 * y * y * y + c1 * y * y
}
