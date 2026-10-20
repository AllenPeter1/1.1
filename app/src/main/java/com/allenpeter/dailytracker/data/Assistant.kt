package com.allenpeter.dailytracker.data

import com.allenpeter.dailytracker.data.db.inMainTotals
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.BankSms
import com.allenpeter.dailytracker.domain.BudgetStatus
import com.allenpeter.dailytracker.domain.Categories
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.Question
import com.allenpeter.dailytracker.domain.ReminderTimes
import com.allenpeter.dailytracker.domain.Repeat
import com.allenpeter.dailytracker.domain.SmartInput
import com.allenpeter.dailytracker.domain.SmartResult
import com.allenpeter.dailytracker.domain.SmartSplit
import com.allenpeter.dailytracker.domain.Knowledge
import kotlinx.coroutines.flow.first
import com.allenpeter.dailytracker.domain.Spoken
import com.allenpeter.dailytracker.domain.TxType
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the assistant did, for the reply card (and the spoken answer). */
data class AssistantReply(
    val heard: String,
    val reply: String,
    val kind: Kind,
    /** Removes what was just added; null for answers. */
    val undo: (suspend () -> Unit)? = null,
    /** Set when an entry was added, so the card can offer "Edit". */
    val entryId: Long? = null,
    /** Set when a task was added, so the card can offer "Edit". */
    val taskId: Long? = null,
    /** The same reply in words that sound natural when read aloud ("32 dirhams", no symbols). */
    val spoken: String = reply,
    /** The question this answered, so follow-ups ("what about last week?") keep the topic. */
    val question: Question? = null,
) {
    enum class Kind { TASK, EXPENSE, INCOME, ANSWER, NOT_UNDERSTOOD }
}

/**
 * The brain behind quick add, the voice assistant and shared SMS: one line in, one action out.
 * Works offline — speech is turned into text by the phone, everything else happens here.
 */
class Assistant(
    private val repository: TrackerRepository,
    private val settingsRepository: SettingsRepository,
    /** For reading the phone's calendar (birthdays, meetings) when the user allowed it. */
    private val context: android.content.Context? = null,
) {

    suspend fun handle(
        input: String,
        source: String,
        defaultTaskDay: LocalDate? = LocalDate.now(),
        today: LocalDate = LocalDate.now(),
        context: Question? = null,
    ): AssistantReply {
        val heard = input.trim()
        val currency = settingsRepository.current().currencyCode
        fun money(c: Long) = Money.format(c, currency)
        fun say(c: Long) = Spoken.money(c, currency)

        // A pasted or shared bank SMS.
        if (heard.length > 40) {
            BankSms.parse(heard, currency)?.let { sms ->
                // Paid in another currency: convert with the remembered (or estimated) rate.
                // `context` here is the follow-up question; the Android context is this.context.
                val android = this.context
                val foreign = sms.currency != null && sms.currency != currency
                val rate = if (foreign && android != null) FxStore.rate(android, sms.currency!!, currency) else null
                val cents = rate?.let { com.allenpeter.dailytracker.domain.FxRates.convert(sms.amountCents, it.value) } ?: sms.amountCents
                val original = if (foreign) "${sms.currency} ${Money.plain(sms.amountCents)}" +
                    (rate?.let { " @ " + com.allenpeter.dailytracker.domain.FxRates.rateText(it.value) } ?: "") else null
                val entity = TxEntity(
                    type = sms.type.name,
                    amountCents = cents,
                    category = sms.category,
                    epochDay = today.toEpochDay(),
                    note = listOfNotNull(sms.merchant, original).joinToString(" · "),
                    payment = sms.payment.name,
                    source = SmsCapture.SOURCE_SMS,
                    externalId = BankSms.fingerprint(null, heard, 0),
                )
                // Already there (spotted from the bank app or wallet, or pasted before)? Don't add it twice.
                if (repository.hasSimilar(entity, System.currentTimeMillis())) {
                    return AssistantReply(heard, "That payment is already in your Daybook.", AssistantReply.Kind.ANSWER, spoken = "That payment is already in your Daybook.")
                }
                val id = repository.addFromSms(entity)
                    ?: return AssistantReply(heard, "That SMS was already added.", AssistantReply.Kind.ANSWER, spoken = "That message is already in your Daybook.")
                val what = if (sms.type == TxType.INCOME) "income" else "expense"
                return AssistantReply(
                    heard = heard,
                    reply = "Added $what ${money(cents)}" + (sms.merchant?.let { " · $it" } ?: "") + " · ${short(sms.type, sms.category)}" +
                        when {
                            original == null -> ""
                            rate == null -> "\nPaid $original — tap Edit to set the exchange rate."
                            rate.sure -> "\nPaid $original."
                            else -> "\nPaid $original at an estimated rate — tap Edit to change it."
                        },
                    kind = if (sms.type == TxType.INCOME) AssistantReply.Kind.INCOME else AssistantReply.Kind.EXPENSE,
                    undo = { repository.getTx(id)?.let { repository.deleteTx(it) } },
                    entryId = id,
                    spoken = if (sms.type == TxType.INCOME) {
                        "Got it. ${say(cents)} received" + (sms.merchant?.let { " from $it" } ?: "") + "."
                    } else {
                        "Got it. ${say(cents)}" + (sms.merchant?.let { " at $it" } ?: "") +
                            ", for ${short(sms.type, sms.category).lowercase()}."
                    },
                )
            }
        }

        // "can you remind me to …" / "please add …" is a request to do it, not a question.
        val said = COMMAND_PREFIX.replace(heard, "").trim().ifEmpty { heard }
        val now = java.time.LocalTime.now()

        // Help about Daysum, small talk, things outside Daysum, nonsense — answered, never saved as tasks.
        Knowledge.understand(said, SmartInput.parse(said, today, now, context), today, now)?.let { k ->
            return knowledgeReply(heard, k, today)
        }

        // One sentence can hold several things: "tomorrow at 2 pm and 4 pm", "coffee 15 and taxi 30".
        val parts = SmartSplit.parseAll(said, today, now, context)
        if (parts.size > 1) return combine(heard, parts.map { one(it, heard, source, defaultTaskDay, today, context, ::money, ::say) })
        return one(parts.first(), heard, source, defaultTaskDay, today, context, ::money, ::say)
    }

    private suspend fun learned(type: TxType, note: String): String? =
        com.allenpeter.dailytracker.domain.LearnedCategories.lookup(settingsRepository.current().learnedCategories, note)
            ?.takeIf { c -> Categories.forType(type).any { it.name == c } }

    private suspend fun knowledgeReply(heard: String, k: Knowledge.Result, today: LocalDate): AssistantReply {
        if (k is Knowledge.Result.FindTask) {
            val words = k.query.lowercase().split(' ').filter { it.length >= 3 && it !in FIND_SKIP }
            val open = repository.allTasks().first().filter { !it.done }
            val hits = open.map { t -> t to words.count { w -> t.text.lowercase().contains(w.removeSuffix("s")) } }
                .filter { it.second > 0 }
                .sortedWith(compareByDescending<Pair<TaskEntity, Int>> { it.second }.thenBy { it.first.epochDay ?: Long.MAX_VALUE })
                .map { it.first }
                .take(3)
            fun whenOf(t: TaskEntity): String = listOfNotNull(
                t.epochDay?.let { Dates.relativeDayLabel(LocalDate.ofEpochDay(it), today) },
                t.remindAt?.let {
                    java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                        .format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
                }?.let { "at $it" },
            ).joinToString(" ").ifEmpty { "with no date" }
            // Also look in the phone's calendar (birthdays, meetings, holidays) if the user allowed it.
            val events = context?.let { ctx ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    PhoneCalendar.search(ctx, k.query, today.minusDays(30), today.plusDays(366))
                }
            }.orEmpty()
            // The next occurrence first (a birthday repeats every year), then the most recent one.
            val upcoming = events.filter { eventDay(it) >= today }.sortedBy { it.start }
            val shownEvents = (upcoming.ifEmpty { events.sortedByDescending { it.start } }).take(3)
            val lines = shownEvents.map { eventLine(it, today) } + hits.map { "\u201c${it.text}\u201d is ${whenOf(it)}." }
            val reply = when {
                lines.isEmpty() -> "I couldn't find \u201c${k.query}\u201d in your tasks or calendar. Want to add it? Say it with a day, like \u201c${k.query} tomorrow 10am\u201d."
                lines.size == 1 -> lines[0]
                else -> "Here's what I found:\n" + lines.joinToString("\n") { "• $it" }
            }
            return AssistantReply(heard, reply, AssistantReply.Kind.ANSWER, taskId = if (events.isEmpty()) hits.singleOrNull()?.id else null)
        }
        val kind = if (k is Knowledge.Result.Gibberish) AssistantReply.Kind.NOT_UNDERSTOOD else AssistantReply.Kind.ANSWER
        return AssistantReply(heard, k.answer, kind, spoken = k.spoken)
    }

    private fun eventDay(e: PhoneCalendar.Event): LocalDate =
        java.time.Instant.ofEpochMilli(e.start).atZone(if (e.allDay) java.time.ZoneOffset.UTC else java.time.ZoneId.systemDefault()).toLocalDate()

    /** "Darthi Fresa's Birthday is on Saturday, 24 October — in 10 days." */
    private fun eventLine(e: PhoneCalendar.Event, today: LocalDate): String {
        val day = eventDay(e)
        val date = day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "EEEE, d MMMM" else "EEEE, d MMMM yyyy", Locale.ENGLISH))
        val time = if (e.allDay) "" else " at " + java.time.Instant.ofEpochMilli(e.start).atZone(java.time.ZoneId.systemDefault())
            .toLocalTime().format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
        val days = java.time.temporal.ChronoUnit.DAYS.between(today, day)
        val rel = when {
            days == 0L -> "today"
            days == 1L -> "tomorrow"
            days > 1 -> "in $days days"
            days == -1L -> "yesterday"
            else -> "${-days} days ago"
        }
        val verb = if (days < 0) "was" else "is"
        return when (days) {
            0L, 1L -> "${e.title} $verb $rel$time ($date)."
            else -> "${e.title} $verb on $date$time — $rel."
        }
    }

    /** Several things added from one sentence, shown and spoken as one reply with one Undo. */
    private fun combine(heard: String, replies: List<AssistantReply>): AssistantReply {
        val tasks = replies.all { it.kind == AssistantReply.Kind.TASK }
        val money = replies.none { it.kind == AssistantReply.Kind.TASK }
        val things = when {
            tasks -> "tasks"
            money -> "entries"
            else -> "items"
        }
        val undos = replies.mapNotNull { it.undo }
        return AssistantReply(
            heard = heard,
            reply = "Added ${replies.size} $things:\n" + replies.joinToString("\n") { "• " + it.reply.removePrefix("Added ") },
            kind = replies.firstOrNull { it.kind != AssistantReply.Kind.TASK }?.kind ?: AssistantReply.Kind.TASK,
            undo = if (undos.isEmpty()) null else ({ undos.forEach { u -> u() } }),
            spoken = "Done. I've added ${replies.size} $things. " + replies.joinToString(" ") { r ->
                r.spoken.removePrefix("Okay, I've added ").removePrefix("Got it. ").removePrefix("Nice. ")
                    .replaceFirstChar { it.uppercase() }
            },
        )
    }

    private suspend fun one(
        r: SmartResult,
        heard: String,
        source: String,
        defaultTaskDay: LocalDate?,
        today: LocalDate,
        context: Question?,
        money: (Long) -> String,
        say: (Long) -> String,
    ): AssistantReply {
        return when (r) {
            SmartResult.Empty -> AssistantReply(
                heard,
                "Sorry, I didn't catch that. Try \"coffee 15\" or \"call mom tomorrow 6pm\".",
                AssistantReply.Kind.NOT_UNDERSTOOD,
                spoken = "Sorry, I didn't catch that. You can say something like, coffee 15.",
            )

            is SmartResult.AddTask -> {
                val day = r.day ?: defaultTaskDay
                val remindAt = r.time?.let { ReminderTimes.toMillis(LocalDateTime.of(day ?: today, it)) }
                val task = TaskEntity(
                    text = r.text.take(MAX_TASK),
                    epochDay = day?.toEpochDay(),
                    remindAt = remindAt,
                    repeatRule = r.repeat.name,
                    important = r.important,
                    listName = r.list,
                )
                val id = repository.addTask(task)
                val parts = buildList {
                    day?.let { add(Dates.relativeDayLabel(it, today)) }
                    r.time?.let { add("at " + it.format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))) }
                    if (r.repeat != Repeat.NONE) add(r.repeat.adjective.lowercase())
                    r.list?.let { add("in $it") }
                }
                AssistantReply(
                    heard = heard,
                    reply = "Added task “${task.text}”" + (if (parts.isEmpty()) "" else " · " + parts.joinToString(" ")),
                    kind = AssistantReply.Kind.TASK,
                    undo = { repository.getTask(id)?.let { repository.deleteTask(it) } },
                    taskId = id,
                    spoken = buildString {
                        append("Okay, I've added ").append(task.text)
                        day?.let { append(", ").append(spokenDay(it, today)) }
                        r.time?.let { t ->
                            append(" at ").append(
                                t.format(DateTimeFormatter.ofPattern(if (t.minute == 0) "h a" else "h:mm a", Locale.ENGLISH)),
                            )
                        }
                        if (r.repeat != Repeat.NONE) append(", ").append(r.repeat.adjective.lowercase())
                        append(".")
                    },
                )
            }

            is SmartResult.AddMoney -> {
                // A category the user taught Daysum ("petrol" → Transport) wins over the guess.
                val cat = learned(r.type, r.note) ?: r.category
                val entity = TxEntity(
                    type = r.type.name,
                    amountCents = r.amountCents,
                    category = cat,
                    epochDay = r.day.toEpochDay(),
                    note = r.note.take(MAX_NOTE),
                    payment = r.payment.name,
                    repeatRule = r.repeat.name,
                    source = source,
                )
                val id = repository.saveTx(entity, today)
                val what = if (r.type == TxType.INCOME) "income" else "expense"
                val extras = buildList {
                    add(short(r.type, cat))
                    if (r.day != today) add(Dates.relativeDayLabel(r.day, today))
                    if (r.repeat != Repeat.NONE) add("repeats " + r.repeat.label.lowercase())
                }
                AssistantReply(
                    heard = heard,
                    reply = "Added $what ${money(r.amountCents)} · " + extras.joinToString(" · "),
                    kind = if (r.type == TxType.INCOME) AssistantReply.Kind.INCOME else AssistantReply.Kind.EXPENSE,
                    undo = { repository.getTx(id)?.let { repository.deleteTx(it) } },
                    entryId = id,
                    spoken = if (r.type == TxType.INCOME) {
                        "Nice. ${say(r.amountCents)} income added."
                    } else {
                        "Got it. ${say(r.amountCents)} for ${short(r.type, cat).lowercase()}" +
                            (if (r.day != today) ", ${spokenDay(r.day, today)}" else "") + "."
                    },
                )
            }

            is SmartResult.Ask -> AssistantReply(
                heard,
                answer(r.question, today, money),
                AssistantReply.Kind.ANSWER,
                spoken = answer(r.question, today, say),
                question = r.question,
            )
        }
    }

    private suspend fun answer(q: Question, today: LocalDate, money: (Long) -> String): String = when (q) {
        is Question.Spent -> {
            val range = q.period.range(today)
            val total = if (q.category != null) repository.spentIn(q.category, range) else repository.spentOnce(range)
            val on = q.category?.let { " on ${short(TxType.EXPENSE, it)}" } ?: ""
            if (total == 0L) "You haven't spent anything$on ${q.period.label}." else "You spent ${money(total)}$on ${q.period.label}."
        }
        is Question.Earned -> {
            val total = if (q.category != null) repository.earnedIn(q.category, q.period.range(today)) else repository.earnedOnce(q.period.range(today))
            val from = q.category?.let { " from ${short(TxType.INCOME, it)}" } ?: ""
            if (total == 0L) "No income$from logged ${q.period.label}." else "You received ${money(total)}$from ${q.period.label}."
        }
        Question.Balance -> "Your balance is ${money(repository.balanceOnce())} — everything in minus everything out."
        Question.BudgetLeft -> {
            val s = settingsRepository.current()
            val spent = repository.spentOnce(today.withDayOfMonth(1).toEpochDay()..today.toEpochDay())
            val b = BudgetStatus.of(s.budgetCents, spent, today)
            when {
                b == null -> "Daysum keeps things simple without budgets. You've spent ${money(spent)} so far this month."
                b.leftCents >= 0 -> "${money(b.leftCents)} left this month — about ${money(b.perDayCents)} a day."
                else -> "You're ${money(-b.leftCents)} over this month's budget."
            }
        }
        is Question.Summary -> {
            val range = q.period.range(today)
            val spent = repository.spentOnce(range)
            val earned = repository.earnedOnce(range)
            val before = repository.spentOnce(q.period.previous(today))
            val cats = repository.spentByCategory(range).take(3)
            val done = repository.tasksDoneBetween(range)
            val due = repository.tasksDueBetween(range)
            buildString {
                append(q.period.heading).append(": ")
                if (spent == 0L && earned == 0L) {
                    append("no money logged yet.")
                } else {
                    append("you spent ").append(money(spent))
                    change(spent, before)?.let { append(", ").append(it).append(" ").append(q.period.previousLabel) }
                    if (earned > 0) append(", and received ").append(money(earned))
                    append(".")
                }
                if (cats.isNotEmpty()) {
                    append("\nMost went to ")
                    append(listText(cats.map { "${short(TxType.EXPENSE, it.category)} ${money(it.total)}" }))
                    append(".")
                }
                if (due > 0) append("\nTasks: $done of $due done.")
            }
        }
        is Question.TopCategories -> {
            val cats = repository.spentByCategory(q.period.range(today))
            val total = cats.sumOf { it.total }
            if (cats.isEmpty() || total == 0L) {
                "No spending logged ${q.period.label}."
            } else {
                "${q.period.heading}, most went to " + listText(
                    cats.take(3).map { "${short(TxType.EXPENSE, it.category)} ${money(it.total)} (${it.total * 100 / total}%)" },
                ) + "."
            }
        }
        is Question.Compare -> {
            val now = repository.spentOnce(q.period.range(today))
            val before = repository.spentOnce(q.period.previous(today))
            when {
                now == 0L && before == 0L -> "No spending ${q.period.label} or ${q.period.previousLabel} to compare."
                before == 0L -> "${q.period.heading} you spent ${money(now)}. Nothing was logged ${q.period.previousLabel}."
                else -> "${q.period.heading} you spent ${money(now)}, ${change(now, before)} ${q.period.previousLabel} (${money(before)})."
            }
        }
        Question.Help -> "I can add tasks and money, and answer things like: weekly report, how much did I spend this week, " +
            "where did my money go, compare with last month, what's my balance, or what are my tasks tomorrow."
        is Question.Tasks -> agenda(q, today)
        is Question.Entries -> entries(q, today, money)
    }

    /**
     * "what are my tasks tomorrow", "tell me tomorrow's meetings", "upcoming meetings this week",
     * "when is my next meeting", "any holidays this week": Daysum's tasks and the phone calendar,
     * kept apart — a holiday or a birthday is not a meeting, and a meeting question isn't a task list.
     */
    private suspend fun agenda(q: Question.Tasks, today: LocalDate): String {
        // MEETING_TASK: a Daysum task that is really a meeting ("Team meeting", "Call Ravi").
        // OCCASION: an all-day calendar entry — holiday, birthday, festival.
        // MEETING_EVENT: a calendar entry with a time.
        val TASK = 0; val MEETING_TASK = 1; val MEETING_EVENT = 2; val OCCASION = 3
        class Item(val day: LocalDate, val sort: Int, val text: String, val kind: Int)
        val zone = java.time.ZoneId.systemDefault()
        val tf = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
        val nowSec = java.time.LocalTime.now().toSecondOfDay()
        val last = minOf(q.until, q.day.plusDays(30))
        val single = q.day == last
        val all = ArrayList<Item>()
        var d = q.day
        while (!d.isAfter(last)) {
            val day = d
            repository.tasksOn(day, includeOpenPast = single && day == today).filter { !it.done }.forEach { t ->
                val at = t.remindAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone) }?.takeIf { it.toLocalDate() == day }?.toLocalTime()
                val overdue = t.epochDay != null && t.epochDay < day.toEpochDay()
                val name = t.text.replaceFirstChar { it.uppercase() }
                all += Item(
                    day,
                    at?.toSecondOfDay() ?: if (overdue) -2 else 90_000,
                    when {
                        at != null -> "$name at ${at.format(tf).lowercase()}"
                        overdue -> "$name (overdue)"
                        else -> name
                    },
                    if (Companion.MEETING_TASK.containsMatchIn(t.text.lowercase())) MEETING_TASK else TASK,
                )
            }
            val events = context?.let { ctx ->
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { PhoneCalendar.eventsOn(ctx, day) }
            }.orEmpty()
            events.forEach { e ->
                all += if (e.allDay) {
                    Item(day, -1, e.title, OCCASION)
                } else {
                    val t = java.time.Instant.ofEpochMilli(e.start).atZone(zone).toLocalTime()
                    Item(day, t.toSecondOfDay(), "${e.title} at ${t.format(tf).lowercase()}", MEETING_EVENT)
                }
            }
            d = d.plusDays(1)
        }
        val sorted = all.sortedWith(compareBy<Item> { it.day }.thenBy { it.sort })
        // What was asked for, and what's worth a short "also" line.
        val (wanted, extra, noun, extraLabel) = when {
            q.events -> Quad(sorted.filter { it.kind == MEETING_EVENT || it.kind == OCCASION }, emptyList<Item>(), "event", "")
            q.meetings -> Quad(
                sorted.filter { it.kind == MEETING_EVENT || it.kind == MEETING_TASK },
                sorted.filter { it.kind == OCCASION },
                "meeting",
                "Also on your calendar",
            )
            else -> Quad(
                sorted.filter { it.kind == TASK || it.kind == MEETING_TASK },
                sorted.filter { it.kind == MEETING_EVENT || it.kind == OCCASION },
                "task",
                "On your calendar",
            )
        }
        fun dayName(x: LocalDate) = when (x) {
            today -> "today"
            today.plusDays(1) -> "tomorrow"
            else -> x.format(DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.ENGLISH))
        }
        fun shortDay(x: LocalDate) = when (x) {
            today -> "today"
            today.plusDays(1) -> "tomorrow"
            else -> "on " + x.format(DateTimeFormatter.ofPattern("EEEE", Locale.ENGLISH))
        }
        val days = java.time.temporal.ChronoUnit.DAYS.between(q.day, last) + 1
        val span = when {
            single -> dayName(q.day)
            q.until == q.day.with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY)) && q.day == today -> "this week"
            q.day.dayOfWeek == java.time.DayOfWeek.MONDAY && q.until == q.day.plusDays(6) && q.day.isAfter(today) -> "next week"
            else -> "in the next $days days"
        }
        // "Durga Puja and Diwali on Saturday" — the secondary line, short.
        fun extraLine(): String {
            if (extra.isEmpty()) return ""
            val parts = extra.groupBy { it.day }.entries.take(4).map { (day, items) ->
                listText(items.take(3).map { it.text }) + (if (single) "" else " " + shortDay(day))
            }
            return "\n$extraLabel: " + parts.joinToString("; ") + (if (extra.groupBy { it.day }.size > 4) "; and more." else ".")
        }

        // "When is my next meeting?" — just the next one still to come.
        if (q.first) {
            val next = wanted.firstOrNull { it.day.isAfter(today) || it.sort < 0 || it.sort >= nowSec }
                ?: return "No ${noun}s coming up $span." + extraLine()
            return "Your next $noun is ${next.text}, ${dayName(next.day)}."
        }

        if (wanted.isEmpty()) {
            val nothing = when {
                q.events -> "Nothing on your calendar $span."
                q.meetings -> "No meetings $span."
                single && q.day == today -> "Nothing left to do today. Enjoy it!"
                else -> "No tasks $span."
            }
            return nothing + extraLine()
        }
        val head = if (single) {
            "${dayName(q.day).replaceFirstChar { it.uppercase() }} you have ${count(wanted.size, noun)}: " +
                listText(wanted.take(6).map { it.text }) + (if (wanted.size > 6) ", and ${wanted.size - 6} more." else ".")
        } else {
            buildString {
                append("${count(wanted.size, noun).replaceFirstChar { it.uppercase() }} $span:")
                val byDay = wanted.groupBy { it.day }
                byDay.entries.take(7).forEach { (day, items) ->
                    append("\n").append(dayName(day).replaceFirstChar { it.uppercase() }).append(" — ")
                    append(listText(items.take(4).map { it.text + if (it.kind == OCCASION) " (all day)" else "" }))
                    if (items.size > 4) append(", and ${items.size - 4} more")
                    append(".")
                }
                if (byDay.size > 7) append("\n…and more after that.")
            }
        }
        return head + extraLine()
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private fun count(n: Int, noun: String) = if (n == 1) "one $noun" else "$n ${noun}s"

    /** "18% less than" / "12% more than" / "about the same as"; null when there's nothing to compare. */
    private fun change(now: Long, before: Long): String? {
        if (before <= 0L) return null
        val pct = ((now - before) * 100 / before).toInt()
        return when {
            pct <= -1 -> "${-pct}% less than"
            pct >= 1 -> "$pct% more than"
            else -> "about the same as"
        }
    }

    private suspend fun entries(q: Question.Entries, today: LocalDate, money: (Long) -> String): String {
        val type = if (q.income) TxType.INCOME else TxType.EXPENSE
        val list = repository.txsBetween(q.from.toEpochDay()..q.to.toEpochDay())
            .filter { it.type == type.name && it.inMainTotals && (q.category == null || it.category == q.category) }
        val what = (if (q.income) "income" else "expense") + (q.category?.let { " on ${short(type, it)}" } ?: "")
        val label = if (q.label.isBlank()) "" else " ${q.label}"
        val onCat = q.category?.let { " on ${short(type, it)}" } ?: ""
        if (list.isEmpty()) return if (q.income) "No income$onCat$label." else "You haven't spent anything$onCat$label."
        fun line(t: com.allenpeter.dailytracker.data.db.TxEntity, withDay: Boolean): String {
            val place = t.note.split(" · ").map { it.trim() }.firstOrNull { it.isNotEmpty() && it.any(Char::isLetter) && !it.matches(Regex("^[A-Za-z]{3}\\s?[\\d.,]+.*$")) }
            val name = short(type, t.category) + (place?.takeIf { !it.equals(t.category, true) }?.let { " · $it" } ?: "")
            val day = if (withDay) " (" + Dates.shortBadge(LocalDate.ofEpochDay(t.epochDay), today) + ")" else ""
            return "${money(t.amountCents)} — $name$day"
        }
        val oneDay = q.from == q.to
        return when (q.pick) {
            Question.Pick.LAST -> "Your last $what$label: " + line(list.first(), !oneDay) + "."
            Question.Pick.FIRST -> "Your first $what$label: " + line(list.last(), !oneDay) + "."
            Question.Pick.BIGGEST -> "Your biggest $what$label: " + line(list.maxBy { it.amountCents }, !oneDay) + "."
            Question.Pick.ALL -> {
                val total = list.sumOf { it.amountCents }
                val head = if (q.income) "You received ${money(total)}$label" else "You spent ${money(total)}$label"
                val shown = list.take(6).joinToString("\n") { "• " + line(it, !oneDay) }
                val more = if (list.size > 6) "\n+ ${list.size - 6} more" else ""
                if (list.size == 1) "$head — " + line(list.first(), !oneDay).substringAfter(" — ") + "." else "$head:\n$shown$more"
            }
        }
    }

    private fun listText(items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + " and " + items.last()
    }

    /** "today", "tomorrow", "on Friday 16 October" — words a voice reads well. */
    private fun spokenDay(day: LocalDate, today: LocalDate): String = when (day) {
        today -> "today"
        today.plusDays(1) -> "tomorrow"
        today.minusDays(1) -> "yesterday"
        else -> "on " + day.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH))
    }

    private fun short(type: TxType, category: String): String =
        Categories.find(type, category).short

    private companion object {
        const val MAX_TASK = 200
        const val MAX_NOTE = 120

        /** "can you remind me to …", "please add …", "could you log …" → just do it. */
        val COMMAND_PREFIX = Regex(
            "^(hey daysum,?\\s+|daysum,?\\s+)?((can|could|would|will) you (please |pls )?|please |pls |plz |kindly )" +
                "(?=(remind|add|create|set|make|log|note|save|schedule|record|put|track|plan|mark|book)\\b)",
            RegexOption.IGNORE_CASE,
        )
        /** Task titles that are really meetings: "team meeting", "call with Ravi", "dentist appointment". */
        val MEETING_TASK = Regex("\\b(meeting|meet|mtg|call|calls|appointment|interview|zoom|teams|standup|stand-up|sync|demo|presentation|webinar|conference|session|visit|doctor|dentist|review)\\b")
        val FIND_SKIP = setOf("the", "and", "for", "with", "appointment", "today", "tomorrow", "this", "week")
    }
}
