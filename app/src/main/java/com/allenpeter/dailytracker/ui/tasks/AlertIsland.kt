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

/** Bell in the header with a count badge; it gives a little ring when something needs attention. */
@Composable
fun BellButton(count: Int, overdue: Boolean, onClick: () -> Unit) {
    val haptic = rememberHaptics()
    val swing = remember { Animatable(0f) }
    LaunchedEffect(count) {
        if (count > 0) {
            for (angle in listOf(18f, -16f, 12f, -8f, 4f, 0f)) swing.animateTo(angle, tween(90))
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
            enter = scaleIn(spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.4f) + fadeIn(),
            exit = scaleOut(tween(180), targetScale = 0.4f) + fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 6.dp, start = 12.dp, end = 12.dp),
        ) {
            AnimatedContent(
                targetState = mode == IslandMode.OPEN,
                transitionSpec = {
                    (fadeIn(tween(220, delayMillis = 90)) + scaleIn(spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow), initialScale = 0.85f))
                        .togetherWith(fadeOut(tween(90)))
                },
                contentAlignment = Alignment.TopCenter,
                label = "island",
            ) { open ->
                if (open) {
                    Expanded(alerts, today, onClose = { onMode(IslandMode.HIDDEN) }, onToggle = {
                        haptic.success()
                        onToggle(it)
                    }, onOpen = onOpen)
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

@Composable
private fun Pill(alerts: List<TaskAlert>, onClick: () -> Unit) {
    val overdue = alerts.count { it.overdue }
    val reminders = alerts.size - overdue
    val pulse = rememberInfiniteTransition(label = "pulse")
    val dot by pulse.animateFloat(0.7f, 1.25f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "dot")
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(IslandBlack)
            .clickable(onClickLabel = "Show overdue tasks and reminders", onClick = onClick)
            .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background((if (overdue > 0) Overdue else Reminder).copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Notifications, contentDescription = null, tint = if (overdue > 0) Overdue else Reminder, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            listOfNotNull(
                overdue.takeIf { it > 0 }?.let { "$it overdue" },
                reminders.takeIf { it > 0 }?.let { if (it == 1) "1 reminder today" else "$it reminders today" },
            ).joinToString(" · ").ifEmpty { "All caught up" },
            color = IslandText,
            style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.width(10.dp))
        Box(Modifier.size(8.dp).scale(dot).clip(CircleShape).background(if (overdue > 0) Overdue else Reminder))
    }
}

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
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(32.dp))
            .background(IslandBlack)
            .padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Needs your attention", color = IslandText, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Box(
                Modifier.size(34.dp).clip(CircleShape).clickable(onClickLabel = "Close", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = IslandMuted, modifier = Modifier.size(20.dp))
            }
        }
        if (alerts.isEmpty()) {
            Row(Modifier.padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text("All caught up — nothing overdue and no reminders left today.", color = IslandMuted, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            Column(
                Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()).padding(top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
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
        (if (past) "Reminder rang · " else "Reminder · ") + (time?.let { ReminderTimes.timeLabel(it, is24) } ?: "today")
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClickLabel = "Open task") { onOpen(t) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(32.dp).clip(CircleShape).clickable(onClickLabel = "Mark done") { onToggle(t) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.RadioButtonUnchecked, contentDescription = "Mark done", tint = IslandMuted, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(t.text, color = IslandText, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (a.overdue) Icons.Rounded.ErrorOutline else Icons.Rounded.Alarm, contentDescription = null, tint = color, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(4.dp))
                Text(detail, color = color, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
