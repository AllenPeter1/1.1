package com.allenpeter.dailytracker.ui.tasks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.ReminderTimes
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.ui.rememberHaptics
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class IslandMode { HIDDEN, PEEK, OPEN }

/** The island peeks only once per app start, not every time Home is shown. */
internal var peekedThisLaunch = false

private val IslandBlack = Color(0xFF0B0B0F)
private val IslandText = Color(0xFFF5F5F7)
private val IslandMuted = Color(0xFFA1A1AA)
private val Overdue = Color(0xFFFF6B5E)
private val Reminder = Color(0xFFFFB547)
private val AllClear = Color(0xFF34D399)

/** Bell in the header with a count badge; it gives a little ring when something needs attention. */
@Composable
fun BellButton(count: Int, overdue: Boolean, ringKey: Int, onClick: () -> Unit) {
    val haptic = rememberHaptics()
    val swing = remember { Animatable(0f) }
    val active = count > 0
    // While something is overdue or a reminder is waiting, the bell keeps ringing gently every few
    // seconds; a new one ([ringKey] changes) gets a longer, stronger ring first.
    LaunchedEffect(active, ringKey) {
        if (!active) {
            swing.snapTo(0f)
            return@LaunchedEffect
        }
        var strong = ringKey > 0
        while (true) {
            val angles = if (strong) listOf(22f, -20f, 18f, -16f, 14f, -12f, 9f, -6f, 3f, 0f) else listOf(16f, -14f, 10f, -7f, 3f, 0f)
            for (a in angles) swing.animateTo(a, tween(85))
            strong = false
            kotlinx.coroutines.delay(if (overdue) 2_500 else 4_000)
        }
    }
    Box {
        Surface(
            onClick = {
                haptic.click()
                onClick()
            },
            shape = CircleShape,
            color = Tracker.colors.card,
            border = BorderStroke(1.dp, Tracker.colors.line),
            modifier = Modifier
                .size(44.dp)
                .semantics {
                    contentDescription = if (count == 0) "Notifications, nothing due" else "Notifications, $count need attention"
                },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    if (count > 0) Icons.Rounded.Notifications else Icons.Rounded.NotificationsNone,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp).rotate(swing.value),
                )
            }
        }
        if (count > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .heightIn(min = 18.dp)
                    .widthIn(min = 18.dp)
                    .clip(CircleShape)
                    .background(if (overdue) Overdue else Reminder)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (count > 9) "9+" else "$count",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/**
 * A Dynamic Island–style panel at the top of Home: a small black pill that peeks with a summary
 * ("2 overdue · 1 reminder"), and grows into a list when tapped (or when the bell is tapped).
 */
@Composable
fun AlertIsland(
    mode: IslandMode,
    alerts: List<TaskAlert>,
    today: LocalDate,
    onMode: (IslandMode) -> Unit,
    onToggle: (TaskEntity) -> Unit,
    onOpen: (TaskEntity) -> Unit,
) {
    val haptic = rememberHaptics()
    // Like the phone's own island (e.g. the charging pill): while it's showing, the status bar
    // icons step aside so the island owns the top of the screen; they come back when it closes.
    val view = androidx.compose.ui.platform.LocalView.current
    val showing = mode != IslandMode.HIDDEN
    androidx.compose.runtime.DisposableEffect(showing) {
        val window = view.context.findActivity()?.window
        val bars = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        if (showing && bars != null) {
            bars.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
        onDispose {
            if (showing) bars?.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
    }
    Box(Modifier.fillMaxSize()) {
        // Tap anywhere outside to close the open island.
        if (mode == IslandMode.OPEN) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.25f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        onMode(IslandMode.HIDDEN)
                    },
            )
        }
        AnimatedVisibility(
            visible = mode != IslandMode.HIDDEN,
            enter = scaleIn(spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.4f, transformOrigin = TransformOrigin(0.5f, 0f)) + fadeIn(),
            exit = scaleOut(tween(180), targetScale = 0.4f, transformOrigin = TransformOrigin(0.5f, 0f)) + fadeOut(tween(180)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            AnimatedContent(
                targetState = mode == IslandMode.OPEN,
                transitionSpec = {
                    (
                        fadeIn(tween(240, delayMillis = 80)) +
                            scaleIn(spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.6f, transformOrigin = TransformOrigin(0.5f, 0f))
                        ).togetherWith(fadeOut(tween(90)) + scaleOut(tween(120), targetScale = 0.9f, transformOrigin = TransformOrigin(0.5f, 0f)))
                },
                contentAlignment = Alignment.TopCenter,
                label = "island",
            ) { open ->
                if (open) {
                    Expanded(
                        alerts = alerts,
                        today = today,
                        onClose = { onMode(IslandMode.HIDDEN) },
                        onToggle = {
                            haptic.success()
                            onToggle(it)
                        },
                        onOpen = onOpen,
                    )
                } else {
                    Pill(alerts) {
                        haptic.click()
                        onMode(IslandMode.OPEN)
                    }
                }
            }
        }
    }
}

/** The compact pill sits up in the status bar, centred like the phone's own camera island. */
@Composable
private fun Pill(alerts: List<TaskAlert>, onClick: () -> Unit) {
    val overdue = alerts.count { it.overdue }
    val reminders = alerts.size - overdue
    val accent = if (overdue > 0) Overdue else Reminder
    val pulse = rememberInfiniteTransition(label = "pulse")
    val dot by pulse.animateFloat(0.7f, 1.3f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "dot")
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .padding(top = 6.dp)
            .height(36.dp)
            .widthIn(min = 190.dp)
            .shadow(14.dp, shape, ambientColor = accent, spotColor = accent)
            .clip(shape)
            .background(IslandBlack)
            .clickable(onClickLabel = "Show overdue tasks and reminders", onClick = onClick)
            .padding(start = 6.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(24.dp).clip(CircleShape).background(accent.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Notifications, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(
            listOfNotNull(
                overdue.takeIf { it > 0 }?.let { "$it overdue" },
                reminders.takeIf { it > 0 }?.let { if (it == 1) "1 reminder" else "$it reminders" },
            ).joinToString(" · ").ifEmpty { "All caught up" },
            color = IslandText,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
        )
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(7.dp).scale(dot).clip(CircleShape).background(accent))
    }
}

/**
 * The open island, in the style of a music player's "now playing" card: a deep tinted surface
 * lit by slowly drifting ambient light in the app's colour and the alert colour.
 */
@Composable
private fun Expanded(
    alerts: List<TaskAlert>,
    today: LocalDate,
    onClose: () -> Unit,
    onToggle: (TaskEntity) -> Unit,
    onOpen: (TaskEntity) -> Unit,
) {
    val context = LocalContext.current
    val is24 = remember { android.text.format.DateFormat.is24HourFormat(context) }
    val overdue = alerts.count { it.overdue }
    val reminders = alerts.size - overdue
    val accent = when {
        overdue > 0 -> Overdue
        reminders > 0 -> Reminder
        else -> AllClear
    }
    val tone = MaterialTheme.colorScheme.primary
    val base = lerp(tone, Color.Black, 0.62f)
    val baseDeep = lerp(tone, Color.Black, 0.82f)
    val drift = rememberInfiniteTransition(label = "ambient")
    val t by drift.animateFloat(0f, 1f, infiniteRepeatable(tween(6_000, easing = LinearEasing), RepeatMode.Reverse), label = "t")
    val shape = RoundedCornerShape(32.dp)

    Column(
        Modifier
            .padding(top = 6.dp, start = 10.dp, end = 10.dp)
            .fillMaxWidth()
            .shadow(28.dp, shape, ambientColor = tone, spotColor = tone)
            .clip(shape)
            .drawBehind {
                drawRect(Brush.linearGradient(listOf(base, baseDeep), start = Offset.Zero, end = Offset(size.width, size.height)))
                // Two soft lights drifting in opposite directions — the "ambient light" glow.
                val r1 = size.width * 0.75f
                val c1 = Offset(size.width * (0.1f + 0.5f * t), size.height * 0.05f)
                drawCircle(Brush.radialGradient(listOf(tone.copy(alpha = 0.75f), Color.Transparent), center = c1, radius = r1), r1, c1)
                val r2 = size.width * 0.6f
                val c2 = Offset(size.width * (0.95f - 0.4f * t), size.height * 0.95f)
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.38f), Color.Transparent), center = c2, radius = r2), r2, c2)
            }
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.04f))), shape)
            .padding(16.dp),
    ) {
        // Header: an "artwork" tile with the count, like the album cover in a player.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(64.dp)
                    .shadow(10.dp, RoundedCornerShape(18.dp), spotColor = accent)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.linearGradient(listOf(accent, lerp(accent, tone, 0.55f)))),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        if (alerts.isEmpty()) Icons.Rounded.CheckCircle else Icons.Rounded.Notifications,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
                    if (alerts.isNotEmpty()) {
                        Text("${alerts.size}", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 22.sp)
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        alerts.isEmpty() -> "All caught up"
                        overdue > 0 -> if (overdue == 1) "1 task overdue" else "$overdue tasks overdue"
                        else -> if (reminders == 1) "1 reminder coming up" else "$reminders reminders coming up"
                    },
                    color = IslandText,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(
                        reminders.takeIf { overdue > 0 && it > 0 }?.let { if (it == 1) "1 reminder coming up" else "$it reminders coming up" },
                        Dates.headerDate(today),
                    ).joinToString(" · ").ifEmpty { "Nothing overdue, no reminders left" },
                    color = IslandMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.12f))
                    .clickable(onClickLabel = "Close", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = IslandText, modifier = Modifier.size(18.dp))
            }
        }

        if (alerts.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            Column(
                Modifier.heightIn(max = 330.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                alerts.forEach { a -> AlertRow(a, today, is24, onToggle, onOpen) }
            }
        }
    }
}

@Composable
private fun AlertRow(a: TaskAlert, today: LocalDate, is24: Boolean, onToggle: (TaskEntity) -> Unit, onOpen: (TaskEntity) -> Unit) {
    val t = a.task
    val color = if (a.overdue) Overdue else Reminder
    val detail = if (a.overdue) {
        "Overdue · " + (t.epochDay?.let { Dates.relativeDayLabel(LocalDate.ofEpochDay(it), today) } ?: "")
    } else {
        val time = t.remindAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalTime() }
        val past = t.remindAt != null && t.remindAt < System.currentTimeMillis()
        val day = t.remindAt?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
        val dayLabel = day?.takeIf { it != today }?.let { Dates.relativeDayLabel(it, today) + " " } ?: ""
        (if (past) "Rang at " else "Reminder · ") + dayLabel + (time?.let { ReminderTimes.timeLabel(it, is24) } ?: "today")
    }
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.09f))
            .border(1.dp, Color.White.copy(alpha = 0.06f), shape)
            .clickable(onClickLabel = "Open task") { onOpen(t) }
            .padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Mark done") { onToggle(t) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.RadioButtonUnchecked, contentDescription = "Mark done", tint = IslandText.copy(alpha = 0.8f), modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(t.text, color = IslandText, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, color = IslandMuted, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.size(30.dp).clip(CircleShape).background(color.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (a.overdue) Icons.Rounded.ErrorOutline else Icons.Rounded.Alarm, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        }
    }
}

/** The Activity behind a Compose view's context. */
private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
