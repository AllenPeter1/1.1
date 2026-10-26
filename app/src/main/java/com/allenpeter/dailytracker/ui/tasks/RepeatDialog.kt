package com.allenpeter.dailytracker.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.allenpeter.dailytracker.domain.Repeat
import com.allenpeter.dailytracker.domain.RepeatRule
import com.allenpeter.dailytracker.domain.RepeatText
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** The five choices in the Repeat dialog. Week and month open a day / date picker. */
private enum class RepeatChoice { NEVER, DAILY, WEEKLY, MONTHLY, YEARLY }

/**
 * How a task repeats — kept to five choices:
 *  - Never, Every day, Every year
 *  - Every week → tick the days (just the task's own day = plain weekly; Mon–Fri = weekdays)
 *  - Every month → tick the dates (just the task's own date = plain monthly)
 * Shows the next few dates so it's clear what will happen before saving.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RepeatDialog(
    current: RepeatRule,
    start: LocalDate,
    onDismiss: () -> Unit,
    onPick: (RepeatRule) -> Unit,
) {
    val workWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    val initialChoice = when {
        current.isDays -> RepeatChoice.WEEKLY
        current.isDates -> RepeatChoice.MONTHLY
        else -> when (current.base) {
            Repeat.NONE -> RepeatChoice.NEVER
            Repeat.DAILY -> RepeatChoice.DAILY
            Repeat.WEEKDAYS, Repeat.WEEKLY -> RepeatChoice.WEEKLY
            Repeat.MONTHLY -> RepeatChoice.MONTHLY
            Repeat.YEARLY -> RepeatChoice.YEARLY
        }
    }
    var choice by rememberSaveable { mutableStateOf(initialChoice) }
    // Ticked days/dates, kept as text so they survive rotation. Start with the task's own day/date
    // (an old "Every weekday" task opens with Mon–Fri ticked).
    var daysRaw by rememberSaveable {
        val start0 = when {
            current.isDays -> current.days
            current.base == Repeat.WEEKDAYS -> workWeek
            else -> setOf(start.dayOfWeek)
        }
        mutableStateOf(start0.joinToString(",") { it.value.toString() })
    }
    var datesRaw by rememberSaveable {
        mutableStateOf((current.dates.ifEmpty { setOf(start.dayOfMonth) }).joinToString(","))
    }
    val days = daysRaw.split(',').mapNotNull { it.toIntOrNull()?.let(DayOfWeek::of) }.toSet()
    val dates = datesRaw.split(',').mapNotNull { it.toIntOrNull() }.toSet()

    val rule = when (choice) {
        RepeatChoice.NEVER -> RepeatRule(Repeat.NONE)
        RepeatChoice.DAILY -> RepeatRule(Repeat.DAILY)
        RepeatChoice.YEARLY -> RepeatRule(Repeat.YEARLY)
        // Stored the simplest way, so older versions understand the common cases.
        RepeatChoice.WEEKLY -> when {
            days.isEmpty() -> RepeatRule(days = emptySet())
            days.size == 7 -> RepeatRule(Repeat.DAILY)
            days == workWeek -> RepeatRule(Repeat.WEEKDAYS)
            days == setOf(start.dayOfWeek) -> RepeatRule(Repeat.WEEKLY)
            else -> RepeatRule(days = days)
        }
        RepeatChoice.MONTHLY -> when {
            dates.isEmpty() -> RepeatRule(dates = emptySet())
            dates == setOf(start.dayOfMonth) -> RepeatRule(Repeat.MONTHLY)
            else -> RepeatRule(dates = dates)
        }
    }

    val locale = Locale.getDefault()
    val dayMonth = start.format(DateTimeFormatter.ofPattern("d MMM", locale))
    fun subtitle(c: RepeatChoice): String? = when (c) {
        RepeatChoice.NEVER -> "Just once"
        RepeatChoice.DAILY -> null
        RepeatChoice.WEEKLY -> if (c == choice) "Tick one or more days" else "Pick the days — e.g. " + RepeatText.weeklyExample(start, locale)
        RepeatChoice.MONTHLY -> if (c == choice) "Tick one or more dates" else "Pick the dates — e.g. " + RepeatText.monthlyExample(start)
        RepeatChoice.YEARLY -> "On $dayMonth"
    }
    fun title(c: RepeatChoice) = when (c) {
        RepeatChoice.NEVER -> "Never"
        RepeatChoice.DAILY -> "Every day"
        RepeatChoice.WEEKLY -> "Every week"
        RepeatChoice.MONTHLY -> "Every month"
        RepeatChoice.YEARLY -> "Every year"
    }

    /** The short tip shown for a few seconds after picking an option. */
    fun tip(c: RepeatChoice) = when (c) {
        // Built from the task's own date, so the example is real (29 Nov → "Every Sunday from 29 Nov").
        RepeatChoice.NEVER -> RepeatText.never(start, locale)
        RepeatChoice.DAILY -> RepeatText.daily(start, locale)
        RepeatChoice.WEEKLY -> RepeatText.weekly(start, locale)
        RepeatChoice.MONTHLY -> RepeatText.monthly(start, locale)
        RepeatChoice.YEARLY -> RepeatText.yearly(start, locale)
    }
    var tipFor by remember { mutableStateOf<RepeatChoice?>(null) }
    var tipTick by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(tipTick) {
        if (tipTick == 0) return@LaunchedEffect
        kotlinx.coroutines.delay(4_000)
        tipFor = null
    }

    val primary = MaterialTheme.colorScheme.primary
    val primarySoft = MaterialTheme.colorScheme.primaryContainer
    val valid = rule.repeats || choice == RepeatChoice.NEVER

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Repeat") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // A one-line tip about the option just picked; fades out after a few seconds.
                androidx.compose.animation.AnimatedVisibility(
                    visible = tipFor != null,
                    enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
                    exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically(),
                ) {
                    val shown = tipFor
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            androidx.compose.material.icons.Icons.Rounded.Lightbulb,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (shown != null) tip(shown) else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
                RepeatChoice.entries.forEach { c ->
                    val on = c == choice
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (on) primarySoft else androidx.compose.ui.graphics.Color.Transparent)
                            .selectable(selected = on, role = Role.RadioButton) {
                                choice = c
                                tipFor = c
                                tipTick++
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                title(c),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (on) primary else MaterialTheme.colorScheme.onSurface,
                            )
                            subtitle(c)?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (on) Icon(Icons.Rounded.Check, contentDescription = null, tint = primary, modifier = Modifier.size(20.dp))
                    }
                    // The pickers open right under their choice.
                    if (on && c == RepeatChoice.WEEKLY) {
                        WeekdayPicker(days) { d ->
                            val next = if (d in days) days - d else days + d
                            daysRaw = next.joinToString(",") { it.value.toString() }
                        }
                    }
                    if (on && c == RepeatChoice.MONTHLY) {
                        DatePickerGrid(dates) { n ->
                            val next = if (n in dates) dates - n else dates + n
                            datesRaw = next.joinToString(",")
                        }
                        if (dates.any { it > 28 }) {
                            Text(
                                "In shorter months, ${dates.filter { it > 28 }.sorted().joinToString(", ") { RepeatRule.ordinal(it) }} falls on the last day.",
                                style = MaterialTheme.typography.labelSmall,
                                color = Tracker.colors.faint,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            )
                        }
                    }
                }
                // What will happen: the next few dates.
                Spacer(Modifier.height(6.dp))
                val preview = if (rule.repeats) rule.upcoming(start, 4) else emptyList()
                val fmt = DateTimeFormatter.ofPattern("EEE d MMM", locale)
                Text(
                    when {
                        !valid && choice == RepeatChoice.WEEKLY -> "Pick at least one day."
                        !valid && choice == RepeatChoice.MONTHLY -> "Pick at least one date."
                        preview.isEmpty() -> "Shows once, then it's done."
                        else -> "Next: " + preview.joinToString(" · ") { it.format(fmt) } + " …"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (valid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onPick(rule) }, enabled = valid) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** M T W T F S S — tap to pick any mix. */
@Composable
private fun WeekdayPicker(selected: Set<DayOfWeek>, onToggle: (DayOfWeek) -> Unit) {
    val locale = Locale.getDefault()
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        DayOfWeek.values().forEach { d ->
            val on = d in selected
            val name = d.getDisplayName(TextStyle.FULL, locale)
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (on) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                    .border(1.5.dp, if (on) MaterialTheme.colorScheme.primary else Tracker.colors.line, CircleShape)
                    .clickable(role = Role.Checkbox) { onToggle(d) }
                    .semantics { contentDescription = name + if (on) ", selected" else "" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    d.getDisplayName(TextStyle.NARROW, locale),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/** 1 … 31 — tap to pick any mix of dates. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DatePickerGrid(selected: Set<Int>, onToggle: (Int) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        maxItemsInEachRow = 7,
    ) {
        (1..31).forEach { n ->
            val on = n in selected
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (on) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable(role = Role.Checkbox) { onToggle(n) }
                    .semantics { contentDescription = RepeatRule.ordinal(n) + if (on) ", selected" else "" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    n.toString(),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}
