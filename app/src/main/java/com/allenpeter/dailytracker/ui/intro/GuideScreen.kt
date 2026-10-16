package com.allenpeter.dailytracker.ui.intro

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.ui.components.PrimaryButton
import com.allenpeter.dailytracker.ui.theme.Tracker
import kotlinx.coroutines.launch

/**
 * "How Daysum works" — a short swipeable guide shown on first install (and from Settings):
 * expenses, income, the net amount, tasks, calendar and the assistant, each with a small picture
 * of the real screen. Skip is always one tap away.
 */
@Composable
fun GuideScreen(
    currencyCode: String,
    finishLabel: String,
    onFinish: () -> Unit,
    onSkip: () -> Unit,
) {
    val pages = guidePages()
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.lastIndex

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding(),
    ) {
        // Top: step count and Skip.
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${pager.currentPage + 1} of ${pages.size}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (!last) {
                TextButton(onClick = onSkip) { Text("Skip") }
            }
        }

        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { index ->
            val page = pages[index]
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 220.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(page.tint.copy(alpha = 0.10f))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    page.picture(currencyCode)
                }
                Spacer(Modifier.height(24.dp))
                Text(
                    page.title,
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    page.body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    page.steps.forEachIndexed { i, step -> Step(i + 1, step, page.tint) }
                }
                Spacer(Modifier.height(16.dp))
            }
        }

        // Bottom: dots and Next / finish.
        Row(
            Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            pages.indices.forEach { i ->
                val selected = i == pager.currentPage
                val w by animateDpAsState(if (selected) 22.dp else 8.dp, label = "dot")
                val col by animateColorAsState(
                    if (selected) MaterialTheme.colorScheme.primary else Tracker.colors.line,
                    label = "dotColor",
                )
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .size(width = w, height = 8.dp)
                        .clip(CircleShape)
                        .background(col),
                )
            }
        }
        PrimaryButton(
            text = if (last) finishLabel else "Next",
            onClick = {
                if (last) onFinish() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            },
            icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 16.dp, top = 4.dp),
        )
    }
}

private class GuidePage(
    val title: String,
    val body: String,
    val steps: List<String>,
    val tint: Color,
    val picture: @Composable (currency: String) -> Unit,
)

@Composable
private fun guidePages(): List<GuidePage> {
    val c = Tracker.colors
    val primary = MaterialTheme.colorScheme.primary
    return listOf(
        GuidePage(
            "Welcome to Daysum",
            "Your tasks, calendar and money in one simple app. Everything stays on your phone — no account needed.",
            listOf(
                "Home shows today: tasks, reminders and what you spent.",
                "The + button adds a task, an expense or income.",
                "Ask AI answers questions and adds things for you.",
            ),
            primary,
        ) { WelcomePicture() },
        GuidePage(
            "Spent money? Add an expense",
            "Every coffee, bill or shopping trip — it takes a few seconds.",
            listOf(
                "Tap + and choose Expense.",
                "Type the amount, pick a category like Food or Transport.",
                "Add a note if you like (shop name), then Save.",
            ),
            c.expense,
        ) { cur -> EntryPicture(expense = true, cur) },
        GuidePage(
            "Got paid? Add income",
            "Salary, freelance work, a gift or a loan you received.",
            listOf(
                "Tap + and choose Income.",
                "Type the amount and pick a category like Salary.",
                "It's added to your Daybook straight away.",
            ),
            c.income,
        ) { cur -> EntryPicture(expense = false, cur) },
        GuidePage(
            "Know your net amount",
            "Net = money in − money out. The Daybook shows it for today, this week, this month or any period.",
            listOf(
                "Green net: you kept money — well done.",
                "Red net: you spent more than came in.",
                "Set a monthly budget in the Daybook to see what's left per day.",
            ),
            primary,
        ) { cur -> NetPicture(cur) },
        GuidePage(
            "Tasks and reminders",
            "Never forget a bill, a call or a meeting.",
            listOf(
                "Tap + and choose Task. Give it a day and time to get a reminder.",
                "Make it repeat — daily, weekly or monthly.",
                "Tick the circle when it's done.",
            ),
            primary,
        ) { TasksPicture() },
        GuidePage(
            "Your calendar",
            "See any day at a glance — what you planned and what you spent.",
            listOf(
                "Open Calendar from the bottom bar.",
                "Dots mark busy days. Tap a day to see its tasks and spending.",
                "Events from your phone's calendar (meetings, birthdays) show too.",
            ),
            primary,
        ) { cur -> CalendarPicture(cur) },
        GuidePage(
            "Just ask — type or speak",
            "Tap Ask AI and say it the way you'd tell a friend.",
            listOf(
                "“lunch 25” adds an expense.",
                "“remind me to pay rent on the 1st” adds a task.",
                "“how much did I spend this month?” gives the answer.",
            ),
            primary,
        ) { cur -> AskPicture(cur) },
    )
}

@Composable
private fun Step(n: Int, text: String, tint: Color) {
    Row(verticalAlignment = Alignment.Top) {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Text("$n", style = MaterialTheme.typography.labelLarge, color = tint, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 3.dp))
    }
}

// ---- Small pictures of the real screens ----

@Composable
private fun MiniCard(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Tracker.colors.card)
            .border(1.dp, Tracker.colors.line, shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

@Composable
private fun IconBubble(icon: ImageVector, tint: Color, size: Int = 38) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size((size * 0.55f).dp)) }
}

@Composable
private fun WelcomePicture() {
    val p = MaterialTheme.colorScheme.primary
    val c = Tracker.colors
    Row(
        Modifier.fillMaxWidth().semantics { contentDescription = "Tasks, Calendar and Daybook" },
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        listOf(
            Triple(Icons.Rounded.TaskAlt, "Tasks", p),
            Triple(Icons.Rounded.CalendarMonth, "Calendar", p),
            Triple(Icons.Rounded.Savings, "Daybook", c.income),
        ).forEach { (icon, label, tint) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconBubble(icon, tint, 64)
                Spacer(Modifier.height(8.dp))
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun EntryPicture(expense: Boolean, currency: String) {
    val c = Tracker.colors
    val tint = if (expense) c.expense else c.income
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        // The + button and its choices.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary) }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = Tracker.colors.faint)
            Chip("Task", false, MaterialTheme.colorScheme.primary)
            Chip("Expense", expense, c.expense)
            Chip("Income", !expense, c.income)
        }
        Spacer(Modifier.height(14.dp))
        MiniCard {
            if (expense) {
                EntryRow("Lulu Hypermarket", "Groceries", "−" + Money.format(4550, currency), tint)
                EntryRow("Careem", "Transport", "−" + Money.format(2200, currency), tint)
            } else {
                EntryRow("Salary", "October", "+" + Money.format(1200000, currency), tint)
                EntryRow("Freelance", "Website job", "+" + Money.format(150000, currency), tint)
            }
        }
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, tint: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) tint else Tracker.colors.card)
            .border(1.dp, if (selected) tint else Tracker.colors.line, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun EntryRow(title: String, sub: String, amount: String, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(tint))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(amount, style = MaterialTheme.typography.titleSmall, color = tint)
    }
}

@Composable
private fun NetPicture(currency: String) {
    val c = Tracker.colors
    MiniCard {
        Text("This month", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Figure("Money in", Money.format(1350000, currency), c.income, Modifier.weight(1f))
            Figure("Money out", Money.format(820000, currency), c.expense, Modifier.weight(1f))
        }
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(c.income.copy(alpha = 0.12f))
                .padding(12.dp),
        ) {
            Column {
                Text("Net", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("+" + Money.format(530000, currency), style = MaterialTheme.typography.titleLarge, color = c.income)
                Text("You kept 39% of what came in.", style = MaterialTheme.typography.bodySmall, color = c.income)
            }
        }
    }
}

@Composable
private fun Figure(label: String, value: String, tint: Color, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall, color = tint, maxLines = 1)
    }
}

@Composable
private fun TasksPicture() {
    val p = MaterialTheme.colorScheme.primary
    MiniCard {
        TaskLine("Pay electricity bill", "Today · 9:00 AM", done = true, repeat = false, tint = p)
        TaskLine("Call Mom", "Today · 6:00 PM", done = false, repeat = true, tint = p)
        TaskLine("Team meeting", "Tomorrow · 10:30 AM", done = false, repeat = false, tint = p)
    }
}

@Composable
private fun TaskLine(title: String, time: String, done: Boolean, repeat: Boolean, tint: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (done) Tracker.colors.income else Tracker.colors.faint,
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            Text(time, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (repeat) Icon(Icons.Rounded.Repeat, contentDescription = "Repeats", tint = tint, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun CalendarPicture(currency: String) {
    val p = MaterialTheme.colorScheme.primary
    val c = Tracker.colors
    val days = listOf("M" to 12, "T" to 13, "W" to 14, "T" to 15, "F" to 16, "S" to 17, "S" to 18)
    MiniCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            days.forEachIndexed { i, (d, n) ->
                val selected = i == 4
                Column(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) p else Color.Transparent)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(d, style = MaterialTheme.typography.labelSmall, color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("$n", style = MaterialTheme.typography.titleSmall, color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface)
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (i in setOf(0, 2, 4)) Box(Modifier.size(5.dp).clip(CircleShape).background(if (selected) Color.White else p))
                        if (i in setOf(1, 4, 5)) Box(Modifier.size(5.dp).clip(CircleShape).background(if (selected) Color.White else c.expense))
                    }
                }
            }
        }
        TaskLine("Dentist", "Friday · 4:00 PM", done = false, repeat = false, tint = p)
        EntryRow("Spent on Friday", "2 entries", "−" + Money.format(8500, currency), c.expense)
    }
}

@Composable
private fun AskPicture(currency: String) {
    val p = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Bubble("lunch 25", mine = true)
        Bubble("Added ${Money.format(2500, currency)} · Food & Dining", mine = false)
        Bubble("how much did I spend this month?", mine = true)
        Bubble("You spent ${Money.format(820000, currency)} this month.", mine = false)
        Row(
            Modifier.align(Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconBubble(Icons.Rounded.Mic, p, 34)
            Box(
                Modifier.clip(RoundedCornerShape(20.dp)).background(p).padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Ask AI", style = MaterialTheme.typography.labelLarge, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Bubble(text: String, mine: Boolean) {
    val p = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .align(if (mine) Alignment.End else Alignment.Start)
            .clip(RoundedCornerShape(16.dp))
            .background(if (mine) p else Tracker.colors.card)
            .border(1.dp, if (mine) p else Tracker.colors.line, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = if (mine) Color.White else MaterialTheme.colorScheme.onSurface)
    }
}
