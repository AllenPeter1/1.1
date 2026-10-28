package com.allenpeter.dailytracker.ui.tasks

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.domain.BudgetLevel
import com.allenpeter.dailytracker.domain.Countdown
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.ui.components.ProgressBar
import com.allenpeter.dailytracker.ui.components.ProgressRing
import com.allenpeter.dailytracker.ui.theme.NumberStyles
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.Instant
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.sin

/** The count-up plays once per app start, not every time Home scrolls back into view. */
private var heroPlayedThisLaunch = false

/**
 * Home's accent card, alive but the same size as before:
 *  - a slow glow keeps circling inside it (theme colour + the bell panel's companion colour)
 *  - on opening, the ring fills and "5 of 8 done" counts up
 *  - the line under the count is the next task with a live countdown (orange in the last 10 min)
 *  - swipe for page 2: the last 7 days' spending as a line, with the week's total
 *  - "Spent today" counts up, with "less / more than your usual day"
 *  - at 100% the ring glows, confetti pops once, and the message changes
 */
@Composable
internal fun LiveHeroCard(state: HomeUiState, nowMillis: Long, onOpenDaybook: () -> Unit) {
    val c = Tracker.colors
    val pal = islandPalette()
    val hero = c.hero
    val shape = RoundedCornerShape(24.dp)
    val loop = rememberInfiniteTransition(label = "hero")
    val t by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(12_000, easing = LinearEasing)), label = "t")
    val pulse by loop.animateFloat(0.9f, 1.15f, infiniteRepeatable(tween(1_300), RepeatMode.Reverse), label = "pulse")

    val intro = remember { Animatable(if (heroPlayedThisLaunch) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!heroPlayedThisLaunch) {
            heroPlayedThisLaunch = true
            intro.animateTo(1f, tween(1_200, easing = FastOutSlowInEasing))
        }
    }
    val k = intro.value

    val total = state.todayTotal
    val done = state.todayDone
    val allDone = total > 0 && done == total
    // Confetti once, when the last task of the day is ticked.
    val confetti = remember { Animatable(1f) }
    // Never start mid-burst (e.g. coming back to Home).
    LaunchedEffect(Unit) { if (confetti.value < 1f && !confetti.isRunning) confetti.snapTo(1f) }
    var wasAllDone by remember { mutableStateOf(allDone) }
    LaunchedEffect(allDone) {
        if (allDone && !wasAllDone) {
            try {
                confetti.snapTo(0f)
                confetti.animateTo(1f, tween(1_800, easing = LinearEasing))
            } finally {
                // If the burst is interrupted (a task unticked, the screen left), clear it so no
                // pieces stay frozen on the card.
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { confetti.snapTo(1f) }
            }
        }
        wasAllDone = allDone
    }
    val burst = confetti.value

    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .drawBehind {
                drawRect(hero)
                val a = t * 2f * Math.PI.toFloat()
                val r1 = size.width * 0.7f
                val c1 = Offset(size.width * 0.5f + cos(a) * size.width * 0.35f, size.height * 0.5f + sin(a) * size.height * 0.35f)
                drawCircle(Brush.radialGradient(listOf(lerp(hero, Color.White, 0.35f).copy(alpha = 0.35f), Color.Transparent), c1, r1), r1, c1)
                val r2 = size.width * 0.6f
                val c2 = Offset(size.width * 0.5f - cos(a) * size.width * 0.4f, size.height * 0.5f - sin(a) * size.height * 0.4f)
                drawCircle(Brush.radialGradient(listOf(pal.glowB.copy(alpha = 0.30f), Color.Transparent), c2, r2), r2, c2)
            }
            .drawWithContent {
                drawContent()
                // Only while everything is done: unticking a task clears any pieces at once.
                if (burst < 1f && allDone) {
                    val colors = listOf(Color(0xFFFFC233), pal.accent, Color(0xFFE0559E), Color(0xFF7BC67E), Color.White, pal.glowB)
                    val origin = Offset(size.width * 0.82f, size.height * 0.2f)
                    for (i in 0 until 22) {
                        val ang = (i / 22f) * 2f * Math.PI.toFloat() + i * 0.37f
                        val speed = size.width * (0.25f + (i % 5) * 0.06f)
                        val p = burst
                        val pos = Offset(
                            origin.x + cos(ang) * speed * p,
                            origin.y + sin(ang) * speed * p + size.height * 0.9f * p * p,
                        )
                        drawRect(
                            colors[i % colors.size].copy(alpha = (1f - p).coerceIn(0f, 1f)),
                            topLeft = pos,
                            size = Size(if (i % 2 == 0) 9f else 6f, if (i % 2 == 0) 5f else 10f),
                        )
                    }
                }
            }
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 16.dp),
    ) {
        // One page only: the week graph was taken out to keep Home calm.
        TasksPage(state, nowMillis, k, allDone, pulse)
        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = c.onHero.copy(alpha = 0.2f))

        // Spent today, counting up, with the week beside it.
        Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Open Daybook", onClick = onOpenDaybook)) {
            // As before: "Spent today" on the left, the amount on the right.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Spent today", style = MaterialTheme.typography.titleMedium, color = c.onHero, modifier = Modifier.weight(1f))
                Text(Money.format((state.spentToday * k).toLong(), state.currencyCode), style = NumberStyles.amountLarge, color = c.onHero, maxLines = 1)
            }
            val b = state.budget
            if (b != null) {
                Spacer(Modifier.height(10.dp))
                ProgressBar(
                    fraction = b.fraction,
                    color = when (b.level) {
                        BudgetLevel.OK -> c.onHero
                        BudgetLevel.WARNING -> Tracker.colors.warning
                        BudgetLevel.OVER -> Tracker.colors.expense
                    },
                    track = c.onHero.copy(alpha = 0.25f),
                    height = 6.dp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (b.leftCents >= 0) {
                        "${Money.format(b.leftCents, state.currencyCode)} left this month · ${Money.format(b.perDayCents, state.currencyCode)}/day"
                    } else {
                        "Over budget by ${Money.format(-b.leftCents, state.currencyCode)} this month"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = c.onHeroMuted,
                )
            }
        }
    }
}

/** Page 1: today's tasks, the ring, and the next task's countdown. */
@Composable
private fun TasksPage(state: HomeUiState, nowMillis: Long, k: Float, allDone: Boolean, pulse: Float) {
    val c = Tracker.colors
    val total = state.todayTotal
    val done = state.todayDone
    val zone = ZoneId.systemDefault()
    val today = state.today
    // The next task today with a time still to come (from every task, whatever tab is showing).
    val next = state.real.values
        .filter { !it.done && it.remindAt != null && it.remindAt > nowMillis && Instant.ofEpochMilli(it.remindAt).atZone(zone).toLocalDate() == today }
        .minByOrNull { it.remindAt!! }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Today's tasks", style = MaterialTheme.typography.labelLarge, color = c.onHeroMuted)
            Text(
                if (total == 0) "Nothing due" else "${Math.round(done * k)} of $total done",
                style = MaterialTheme.typography.headlineSmall,
                color = c.onHero,
            )
            // The motivation line always shows (except when all is done, which has its own message).
            if (!allDone) {
                Text(
                    when {
                        state.overdue > 0 -> "${state.overdue} overdue — worth a look"
                        state.message.isNotBlank() -> state.message
                        total == 0 -> "Plan your day with a task or two."
                        else -> "Keep going — one at a time."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = c.onHeroMuted,
                    maxLines = 2,
                )
            }
            Spacer(Modifier.height(6.dp))
            when {
                allDone -> Text(
                    "All done — enjoy your " + if (java.time.LocalTime.now().hour >= 17) "evening" else "day",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = c.onHero,
                )
                else -> {}
            }
        }
        Spacer(Modifier.width(12.dp))
        val fraction = if (total == 0) 0f else done.toFloat() / total
        Box(contentAlignment = Alignment.Center) {
            // At 100% the ring gets a soft breathing glow.
            if (allDone) Box(Modifier.size(78.dp).scale(pulse).clip(CircleShape).background(c.onHero.copy(alpha = 0.16f)))
            ProgressRing(
                fraction = fraction * k,
                size = 64.dp,
                color = c.onHero,
                track = c.onHero.copy(alpha = 0.25f),
                modifier = Modifier.semantics { contentDescription = "${(fraction * 100).toInt()} percent of today's tasks done" },
            ) {
                Text("${(fraction * 100 * k).toInt()}%", style = NumberStyles.small, color = c.onHero)
            }
        }
    }
    // The next reminder, in its own row: ⏰ · "NEXT · 6:00 PM" over the name · white "in 3 min" pill.
    // Only white on the theme colour, so it suits every theme; very close, the pill gently pulses.
    if (!allDone && next != null) {
        val at = next.remindAt!!
        val soon = at - nowMillis <= 10 * 60_000L
        val context = androidx.compose.ui.platform.LocalContext.current
        val time = com.allenpeter.dailytracker.domain.ReminderTimes.timeLabel(
            Instant.ofEpochMilli(at).atZone(zone).toLocalTime(),
            android.text.format.DateFormat.is24HourFormat(context),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(c.onHero.copy(alpha = 0.14f))
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(c.onHero.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(androidx.compose.material.icons.Icons.Rounded.Alarm, contentDescription = null, tint = c.onHero, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "NEXT · " + time.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = c.onHeroMuted,
                    maxLines = 1,
                )
                Text(
                    next.text,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = c.onHero,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                Countdown.until(at, nowMillis),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = c.hero,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .scale(if (soon) pulse else 1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(c.onHero)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

/** Page 2: spending over the last 7 days as a line, with the week's total and day letters. */
@Composable
private fun WeekPage(state: HomeUiState) {
    val c = Tracker.colors
    val week = state.glance.week
    val total = week.sum()
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Last 7 days", style = MaterialTheme.typography.labelLarge, color = c.onHeroMuted, modifier = Modifier.weight(1f))
            Text(
                Money.format(total, state.currencyCode),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = c.onHero,
            )
        }
        Spacer(Modifier.height(6.dp))
        if (week.size == 7 && total > 0) {
            Sparkline(week, c.onHero, Modifier.fillMaxWidth().height(58.dp))
            // Day letters under each point, today last.
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                (6 downTo 0).forEach { back ->
                    val d = state.today.minusDays(back.toLong())
                    Text(
                        d.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = if (back == 0) FontWeight.Bold else FontWeight.Normal),
                        color = if (back == 0) c.onHero else c.onHeroMuted,
                    )
                }
            }
        } else {
            Text(
                "No spending logged this week yet.",
                style = MaterialTheme.typography.bodySmall,
                color = c.onHeroMuted,
                modifier = Modifier.padding(top = 18.dp),
            )
        }
    }
}

/** This month's money in and out (kept for later; the card's page 2 shows the week instead). */
@Suppress("unused")
@Composable
private fun MonthPage(state: HomeUiState) {
    val c = Tracker.colors
    val g = state.glance
    Column {
        Text("This month", style = MaterialTheme.typography.labelLarge, color = c.onHeroMuted)
        Spacer(Modifier.height(4.dp))
        Row {
            Column(Modifier.weight(1f)) {
                Text("Money in", style = MaterialTheme.typography.labelSmall, color = c.onHeroMuted)
                Text(Money.format(g.monthIn, state.currencyCode, showDecimals = false), style = MaterialTheme.typography.titleLarge, color = c.onHero, maxLines = 1)
            }
            Column(Modifier.weight(1f)) {
                Text("Money out", style = MaterialTheme.typography.labelSmall, color = c.onHeroMuted)
                Text(Money.format(g.monthOut, state.currencyCode, showDecimals = false), style = MaterialTheme.typography.titleLarge, color = c.onHero, maxLines = 1)
            }
        }
        Spacer(Modifier.height(10.dp))
        val share = if (g.monthIn > 0) (g.monthOut.toFloat() / g.monthIn).coerceIn(0f, 1f) else 0f
        ProgressBar(fraction = share, color = c.onHero, track = c.onHero.copy(alpha = 0.25f), height = 6.dp)
        Spacer(Modifier.height(6.dp))
        Text(
            listOfNotNull(
                if (g.monthIn > 0) "${Math.round(g.monthOut * 100.0 / g.monthIn)}% of what came in is spent" else null,
                g.topCategory?.let { "Top: $it" },
            ).joinToString(" · ").ifEmpty { "Nothing logged this month yet" },
            style = MaterialTheme.typography.labelSmall,
            color = c.onHeroMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** "Less than your usual day" — today against the 6 days before it. */
private fun usualDay(state: HomeUiState): String? {
    val w = state.glance.week
    if (w.size < 7) return null
    val before = w.dropLast(1)
    if (before.all { it == 0L }) return null
    val avg = before.sum() / 6.0
    val today = state.spentToday
    return when {
        today == 0L -> "Nothing spent yet today"
        today < avg * 0.8 -> "Less than your usual day"
        today > avg * 1.2 -> "More than your usual day"
        else -> "About your usual day"
    }
}

/** The last 7 days as a small line; today's point is a dot. */
@Composable
private fun Sparkline(values: List<Long>, color: Color, modifier: Modifier) {
    Canvas(modifier.semantics { contentDescription = "Spending over the last 7 days" }) {
        if (values.size < 2) return@Canvas
        val max = (values.maxOrNull() ?: 0L).coerceAtLeast(1L).toFloat()
        val step = size.width / (values.size - 1)
        val pad = 4.dp.toPx()
        val pts = values.mapIndexed { i, v -> Offset(i * step, pad + (size.height - pad * 2) * (1f - v / max)) }
        for (i in 0 until pts.size - 1) {
            drawLine(color.copy(alpha = 0.9f), pts[i], pts[i + 1], strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
        }
        drawCircle(color, 4.dp.toPx(), pts.last())
        drawCircle(color.copy(alpha = 0.3f), 7.dp.toPx(), pts.last(), style = Stroke(1.5.dp.toPx()))
    }
}
