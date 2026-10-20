package com.allenpeter.dailytracker.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** Periods the assistant understands in questions ("this week", "last month" …). */
enum class AskPeriod(val label: String, val heading: String) {
    TODAY("today", "Today"),
    YESTERDAY("yesterday", "Yesterday"),
    WEEK("this week", "This week so far"),
    LAST_WEEK("last week", "Last week"),
    MONTH("this month", "This month so far"),
    LAST_MONTH("last month", "Last month"),
    YEAR("this year", "This year so far");

    /** Inclusive epoch-day range; weeks start on Monday. */
    fun range(today: LocalDate): LongRange = when (this) {
        TODAY -> today.toEpochDay()..today.toEpochDay()
        YESTERDAY -> today.minusDays(1).toEpochDay()..today.minusDays(1).toEpochDay()
        WEEK -> monday(today).toEpochDay()..today.toEpochDay()
        LAST_WEEK -> monday(today).minusWeeks(1).toEpochDay()..monday(today).minusDays(1).toEpochDay()
        MONTH -> today.withDayOfMonth(1).toEpochDay()..today.toEpochDay()
        LAST_MONTH -> today.minusMonths(1).withDayOfMonth(1).toEpochDay()..today.withDayOfMonth(1).minusDays(1).toEpochDay()
        YEAR -> today.withDayOfYear(1).toEpochDay()..today.toEpochDay()
    }

    /**
     * The fair comparison for this period: the same number of days one period earlier
     * ("this week so far" vs the same weekdays last week), or the whole previous period.
     */
    fun previous(today: LocalDate): LongRange = when (this) {
        TODAY -> range(today.minusDays(1))
        YESTERDAY -> range(today.minusDays(1))
        WEEK -> range(today.minusWeeks(1))
        LAST_WEEK -> LAST_WEEK.range(today.minusWeeks(1))
        MONTH -> Insights.sameDaysLastMonth(today)
        LAST_MONTH -> LAST_MONTH.range(today.minusMonths(1))
        YEAR -> {
            val last = today.minusYears(1)
            last.withDayOfYear(1).toEpochDay()..last.toEpochDay()
        }
    }

    /** "last week", "the same days last month" — how [previous] reads in a sentence. */
    val previousLabel: String
        get() = when (this) {
            TODAY -> "yesterday"
            YESTERDAY -> "the day before"
            WEEK -> "the same days last week"
            LAST_WEEK -> "the week before"
            MONTH -> "the same days last month"
            LAST_MONTH -> "the month before"
            YEAR -> "the same time last year"
        }

    private companion object {
        fun monday(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
}

sealed interface Question {
    data class Spent(val period: AskPeriod, val category: String?) : Question
    data class Earned(val period: AskPeriod, val category: String? = null) : Question
    data object Balance : Question
    data object BudgetLeft : Question
    /**
     * "what are my tasks tomorrow", "tell me tomorrow's meetings", "upcoming meetings this week",
     * "when is my next meeting": tasks (and the phone calendar's events) from [day] to [until].
     * [meetings] = only meetings, calls and calendar events; [first] = just the next one.
     */
    data class Tasks(
        val day: LocalDate,
        val until: LocalDate = day,
        val meetings: Boolean = false,
        val first: Boolean = false,
        /** "events", "calendar", "holidays", "birthdays": everything on the calendar, all-day ones too. */
        val events: Boolean = false,
    ) : Question
    /** "weekly report", "summary", "how am I doing this month" */
    data class Summary(val period: AskPeriod) : Question
    /** "where did my money go", "top categories" */
    data class TopCategories(val period: AskPeriod) : Question
    /** "compare with last month", "this week vs last week" */
    data class Compare(val period: AskPeriod) : Question
    /**
     * Single entries rather than a total: "what is the last expense on Saturday", "my biggest expense
     * this month", "what did I spend on 17 Oct", "list yesterday's expenses". [from]..[to] inclusive;
     * [label] reads in a sentence ("on Sat 17 Oct", "this month", "" for any time).
     */
    data class Entries(
        val from: LocalDate,
        val to: LocalDate,
        val label: String,
        val pick: Pick,
        val income: Boolean = false,
        val category: String? = null,
    ) : Question

    enum class Pick { LAST, FIRST, BIGGEST, ALL }

    /** A question we couldn't match: answered with what the assistant can do, never added as a task. */
    data object Help : Question
}

sealed interface SmartResult {
    data class AddTask(
        val text: String,
        val day: LocalDate?,
        val time: LocalTime?,
        val repeat: Repeat = Repeat.NONE,
        val important: Boolean = false,
        val list: String? = null,
    ) : SmartResult

    data class AddMoney(
        val type: TxType,
        val amountCents: Long,
        val category: String,
        val note: String,
        val payment: Payment,
        val day: LocalDate,
        val repeat: Repeat = Repeat.NONE,
    ) : SmartResult

    data class Ask(val question: Question) : SmartResult
    data object Empty : SmartResult
}

/**
 * Turns one line of plain words — typed or spoken — into a task, a money entry or a question:
 *
 *  - "coffee 15"                       → expense 15, Food & Dining
 *  - "lunch 32 card"                   → expense 32, Food & Dining, paid by card
 *  - "salary 12000"                    → income, Salary
 *  - "call bank tomorrow 10am"         → task tomorrow with a 10:00 reminder
 *  - "pay rent every month on the 1st" → repeating task
 *  - "gym every weekday 6pm #health !" → important repeating task in the "Health" list
 *  - "how much did I spend this week"  → question
 *
 * Everything runs on the phone; no internet or AI service is involved.
 */
object SmartInput {

    /**
     * [context] is the previous question in the same conversation, so short follow-ups like
     * "what about last week?" or "and food?" keep the topic.
     */
    fun parse(
        input: String,
        today: LocalDate = LocalDate.now(),
        now: LocalTime = LocalTime.now(),
        context: Question? = null,
    ): SmartResult {
        val original = NumberWords.normalize(input.trim().replace(Regex("\\s+"), " "))
        if (original.isEmpty()) return SmartResult.Empty
        val lower = original.lowercase()
        if (context != null) followUp(lower, context, today)?.let { return SmartResult.Ask(it) }
        question(lower, today)?.let { return SmartResult.Ask(it) }

        val w = Work(original)

        // Leading filler: "remind me to …", "add task …", "I need to …".
        w.cutFirst(
            Regex(
                "^(please\\s+)?(remind me (to|about|that)|i need to|i have to|i must|don'?t forget to|" +
                    "(add|create|schedule|set|make) (a |an |new )?(task|reminder|to ?do)( for| to| about| on)?|new task|to ?do:?|task:?)(\\s+|$)",
            ),
        )

        // List tag and importance.
        var list: String? = null
        w.cutFirst(Regex("(?<=^|\\s)#([\\p{L}\\p{N}_-]{1,24})")) { m -> list = m.groupValues[1].replaceFirstChar { it.uppercase() } }
        var important = false
        if (w.cutAll(Regex("!+"))) important = true
        if (w.cutFirst(Regex("\\b(important|urgent|asap|high priority)\\b"))) important = true

        // Repeats.
        var repeat = Repeat.NONE
        var repeatDay: DayOfWeek? = null
        when {
            w.cutFirst(Regex("\\b(on\\s+)?(every\\s*week\\s*days?|every\\s+weekday|weekdays|mon(day)?\\s*(to|-)\\s*fri(day)?)\\b")) -> repeat = Repeat.WEEKDAYS
            w.cutFirst(Regex("\\b(every\\s*day|everyday|daily|each day)\\b")) -> repeat = Repeat.DAILY
            w.cutFirst(Regex("\\b(every|each)\\s+(${WEEKDAY_ALT})\\b")) { m -> repeatDay = weekday(m.groupValues[2]) } -> repeat = Repeat.WEEKLY
            w.cutFirst(Regex("\\b(every\\s*week|weekly|each week)\\b")) -> repeat = Repeat.WEEKLY
            w.cutFirst(Regex("\\b(every\\s*month|monthly|each month)\\b")) -> repeat = Repeat.MONTHLY
            w.cutFirst(Regex("\\b(every\\s*year|yearly|annually|each year)\\b")) -> repeat = Repeat.YEARLY
        }

        // Time of day.
        var time: LocalTime? = null
        var day: LocalDate? = null
        w.cutFirst(Regex("\\bin\\s+(\\d{1,3})\\s*(min|mins|minutes|minute|hour|hours|hr|hrs|h)\\b")) { m ->
            val n = m.groupValues[1].toLong()
            val at = LocalDateTime.of(today, now).plusMinutes(if (m.groupValues[2].startsWith("h")) n * 60 else n)
            time = at.toLocalTime().withSecond(0).withNano(0)
            day = at.toLocalDate()
        }
        if (time == null) {
            w.cutFirst(Regex("\\b(?:at\\s+|by\\s+)?(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm|a\\.m\\.?|p\\.m\\.?)(?=\\s|$|[,;])")) { m ->
                time = clock(m.groupValues[1].toInt(), m.groupValues[2].ifEmpty { "0" }.toInt(), m.groupValues[3].startsWith("p"))
            }
        }
        if (time == null) {
            w.cutFirst(Regex("\\b(?:at\\s+|by\\s+)?([01]?\\d|2[0-3]):([0-5]\\d)\\b")) { m ->
                time = LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt())
            }
        }
        if (time == null) {
            w.cutFirst(Regex("\\bat\\s+(\\d{1,2})\\b(?!\\s*(aed|dhs?|inr|rs|usd|k\\b|%|[₹\$€£]))")) { m ->
                val h = m.groupValues[1].toInt()
                // "at 5" means 5 pm; "at 9" means 9 am — what people usually mean for reminders.
                time = when {
                    h in 1..6 -> LocalTime.of(h + 12, 0)
                    h in 7..23 -> LocalTime.of(h, 0)
                    else -> null
                }
            }
        }
        if (time == null) {
            when {
                w.cutFirst(Regex("\\b(in the\\s+|this\\s+)?morning\\b")) -> time = LocalTime.of(9, 0)
                w.cutFirst(Regex("\\b(at|by|around|before)\\s+(noon|midday)\\b|\\bmidday\\b")) -> time = LocalTime.of(12, 0)
                w.cutFirst(Regex("\\b(in the\\s+|this\\s+)?afternoon\\b")) -> time = LocalTime.of(14, 0)
                w.cutFirst(Regex("\\b(in the\\s+|this\\s+)?evening\\b")) -> time = LocalTime.of(18, 0)
                w.cutFirst(Regex("\\btonight\\b")) -> {
                    time = LocalTime.of(20, 0)
                    day = today
                }
            }
        } else {
            // "tomorrow morning 10 am": the clock time wins; drop the leftover part-of-day word.
            w.cutAll(Regex("\\b(in the\\s+|this\\s+)?(morning|afternoon|evening|night)\\b"))
        }

        // Date.
        var dayOfMonth: Int? = null
        // A bare weekday ("on Saturday", not "next Saturday"): upcoming for a task, the last one for money.
        var plainWeekday: DayOfWeek? = null
        if (day == null) {
            when {
                w.cutFirst(Regex("\\b(the\\s+)?day after tomorrow\\b")) -> day = today.plusDays(2)
                w.cutFirst(Regex("\\b(tomorrow|tmrw|tmr|tomo|tommorow|tomorow)\\b")) -> day = today.plusDays(1)
                w.cutFirst(Regex("\\btoday\\b")) -> day = today
                w.cutFirst(Regex("\\byesterday\\b")) -> day = today.minusDays(1)
                w.cutFirst(Regex("\\bnext week\\b")) -> day = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
                w.cutFirst(Regex("\\bnext month\\b")) -> day = today.plusMonths(1).withDayOfMonth(1)
                w.cutFirst(Regex("\\bin\\s+(\\d{1,3}|a|one|two|three)\\s*(day|days|week|weeks|month|months)\\b")) { m ->
                    val n = when (val g = m.groupValues[1]) { "a", "one" -> 1L; "two" -> 2L; "three" -> 3L; else -> g.toLong() }
                    day = when {
                        m.groupValues[2].startsWith("day") -> today.plusDays(n)
                        m.groupValues[2].startsWith("week") -> today.plusWeeks(n)
                        else -> today.plusMonths(n)
                    }
                } -> Unit
                w.cutFirst(Regex("\\b(?:on\\s+)?(?:the\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?($MONTH_ALT)[a-z]*\\b")) { m ->
                    day = monthDay(today, m.groupValues[2], m.groupValues[1].toInt())
                } -> Unit
                w.cutFirst(Regex("\\b(?:on\\s+)?($MONTH_ALT)[a-z]*\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b")) { m ->
                    day = monthDay(today, m.groupValues[1], m.groupValues[2].toInt())
                } -> Unit
                w.cutFirst(Regex("\\b(?:on\\s+)?(\\d{1,2})[/-](\\d{1,2})(?:[/-](\\d{2,4}))?\\b")) { m ->
                    // Day first, as written in the Gulf and India: 15/10 = 15 October.
                    val y = m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt()?.let { if (it < 100) 2000 + it else it } ?: today.year
                    day = runCatching { LocalDate.of(y, m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull()
                } -> Unit
                w.cutFirst(Regex("\\b(?:on\\s+|this\\s+|next\\s+|coming\\s+)?($WEEKDAY_ALT)\\b")) { m ->
                    val dow = weekday(m.groupValues[1])
                    if (dow != null) {
                        day = if (m.value.trim().startsWith("next") || m.value.trim().startsWith("coming")) {
                            today.with(TemporalAdjusters.next(dow))
                        } else {
                            if (!m.value.trim().startsWith("this")) plainWeekday = dow
                            today.with(TemporalAdjusters.nextOrSame(dow))
                        }
                    }
                } -> Unit
                w.cutFirst(Regex("\\b(?:on\\s+)?(?:the\\s+)?(\\d{1,2})(st|nd|rd|th)\\b")) { m -> dayOfMonth = m.groupValues[1].toInt() } -> Unit
                w.cutFirst(Regex("\\bon\\s+(?:the\\s+)?(\\d{1,2})\\b(?![.,]\\d)")) { m -> dayOfMonth = m.groupValues[1].toInt() } -> Unit
            }
        }
        if (repeat == Repeat.WEEKLY && repeatDay != null && day == null) day = today.with(TemporalAdjusters.nextOrSame(repeatDay!!))

        // Amount (only taken out of the text if this turns out to be money).
        val amount = findAmount(w.low())
        val low = w.low()
        val expenseVerb = EXPENSE_VERB.containsMatchIn(low)
        // "500 from dad" is money coming in; "groceries from lulu 50" is still spending.
        val incomeVerb = INCOME_VERB.containsMatchIn(low) ||
            (Regex("\\bfrom\\b").containsMatchIn(low) && !expenseVerb && !CategoryGuess.knows(TxType.EXPENSE, low))
        val startsWithTaskVerb = TASK_VERB.containsMatchIn(low.trimStart())
        val restWords = low.split(' ').filter { it.isNotBlank() && it.any(Char::isLetter) }

        // "paid 30 for lunch on Saturday" (on a Tuesday) = last Saturday.
        val pastWeekday = plainWeekday != null && amount != null && time == null &&
            (expenseVerb || incomeVerb || CategoryGuess.knows(TxType.EXPENSE, low) || CategoryGuess.knows(TxType.INCOME, low))
        if (pastWeekday) day = today.with(TemporalAdjusters.previousOrSame(plainWeekday!!))
        val futureDate = (day?.isAfter(today) == true) || (dayOfMonth != null && dayOfMonth!! > today.dayOfMonth && !expenseVerb && !incomeVerb)
        val isMoney = amount != null && !futureDate && time == null && list == null &&
            !(startsWithTaskVerb && !expenseVerb && !incomeVerb && !amount.marked) &&
            (
                expenseVerb || incomeVerb || amount.marked ||
                    CategoryGuess.knows(TxType.EXPENSE, low) || CategoryGuess.knows(TxType.INCOME, low) ||
                    restWords.size <= 3
                )

        if (isMoney && amount != null) {
            w.cut(amount.range)
            val type = if (incomeVerb && !expenseVerb) TxType.INCOME else TxType.EXPENSE
            var payment = Payment.UNSET
            PAYMENTS.forEach { (p, rx) ->
                if (payment == Payment.UNSET && w.cutFirst(rx)) payment = p
            }
            w.cutAll(EXPENSE_VERB)
            if (type == TxType.INCOME) w.cutAll(Regex("\\b(salary|received|receive|earned|earn|income|credited|got paid|got)\\b"))
            val moneyDay = day ?: dayOfMonth?.let { pastDayOfMonth(today, it) } ?: today
            val note = tidy(w.text(), stripFillers = true)
            val catSource = low + " " + note.lowercase()
            val category = CategoryGuess.guess(type, catSource).let { c ->
                if (type == TxType.INCOME && c == "Other" && Regex("\\bsalary\\b").containsMatchIn(low)) "Salary" else c
            }
            return SmartResult.AddMoney(
                type = type,
                amountCents = amount.cents,
                category = category,
                note = note,
                payment = payment,
                day = if (moneyDay.isAfter(today)) today else moneyDay,
                repeat = if (repeat in Repeat.forMoney) repeat else Repeat.NONE,
            )
        }

        val taskDay = day
            ?: dayOfMonth?.let { futureDayOfMonth(today, it) }
            ?: time?.let { if (it.isAfter(now)) today else today.plusDays(1) }
        val text = tidy(w.text(), stripFillers = false)
            .replace(Regex("^(?i)(add|create|put|set up|setup|new|schedule)\\s+(a |an |the |my )?(?=(meeting|call|appointment|event|reminder|interview|session|class|party|dinner|lunch|trip|flight|visit)\\b)"), "")
            .replaceFirstChar { it.uppercase() }
            .ifBlank { "Reminder" }
        return SmartResult.AddTask(
            text = text,
            day = taskDay,
            time = time,
            repeat = repeat,
            important = important,
            list = list,
        )
    }

    // ---- Questions (mostly from the voice assistant) ----

    private val REPORT = Regex(
        "\\b(summary|summarise|summarize|sum up|report|overview|recap|round ?up|breakdown|review|status|insights?|analysis|" +
            "stats|statistics|how am i doing|how did i do|how'?s my (day|week|month|year)|how was my (day|week|month|year))\\b",
    )
    private val TOP = Regex(
        "\\b(where (did|does|has) (all )?(my money|it|that|the money) go|where did i spend|top (spending|categories|category|expenses)|biggest (expense|spend|category)|" +
            "spent (the )?most|most (spent|spending|money)|by category|category ?wise|categories|break ?-?ups?|break ?downs?|split ?up|spending split)\\b",
    )
    private val COMPARE = Regex("\\b(compare|compared|comparison|vs|versus|than last|difference|better or worse)\\b")
    private val FUTURE_HINT = Regex("\\b(tomorrow|tonight|next|on (mon|tue|wed|thu|fri|sat|sun)|at \\d|\\d\\s*(am|pm))\\b")

    /** A period mentioned anywhere in [q], or null. "weekly report" → this week. */
    fun periodIn(q: String): AskPeriod? = when {
        Regex("\\byesterday\\b").containsMatchIn(q) -> AskPeriod.YESTERDAY
        Regex("\\b(last|previous|past) week\\b").containsMatchIn(q) -> AskPeriod.LAST_WEEK
        Regex("\\b(last|previous|past) month\\b").containsMatchIn(q) -> AskPeriod.LAST_MONTH
        Regex("\\b(this year|year so far|yearly|annual|annually|ytd)\\b").containsMatchIn(q) -> AskPeriod.YEAR
        Regex("\\b(this month|month|monthly)\\b").containsMatchIn(q) -> AskPeriod.MONTH
        Regex("\\b(this week|week|weekly)\\b").containsMatchIn(q) -> AskPeriod.WEEK
        Regex("\\b(today|daily|so far today)\\b").containsMatchIn(q) -> AskPeriod.TODAY
        Regex("\\b(overall|total|in total|altogether|so far)\\b").containsMatchIn(q) -> AskPeriod.MONTH
        else -> null
    }

    private fun categoryIn(q: String): String? {
        val on = Regex("\\b(?:on|for|in)\\s+([a-z &]+?)(?:\\s+(this|last|today|yesterday|in|so far)\\b|$)").find(q)?.groupValues?.get(1)
        val probe = on ?: q
        return CategoryGuess.guess(TxType.EXPENSE, probe).takeIf { it != "Other" }
    }

    private fun question(low: String, today: LocalDate): Question? {
        val q = low.trim().trimEnd('?', '.', '!').trim()
        val startsAsQuestion = Regex("^(how|what|what's|whats|show|tell|list|read|which|where|do i|did i|am i|give me|can you|could you|please show|i want|i'd like|let me see|my)\\b").containsMatchIn(q)
        val taskLike = TASK_VERB.containsMatchIn(q) && !Regex("^(check|review)\\s+(my|the)?\\s*(spending|expenses|budget|money|summary|report)").containsMatchIn(q)
        // "weekly report", "summary", "where did my money go", "compare with last month" are questions
        // even without a question word — unless it's clearly a to-do ("send the weekly report tomorrow").
        val reportLike = !taskLike && !FUTURE_HINT.containsMatchIn(q) &&
            (REPORT.containsMatchIn(q) || TOP.containsMatchIn(q) || COMPARE.containsMatchIn(q))
        val asks = startsAsQuestion || q.endsWith("?") || low.trim().endsWith("?") || reportLike
        // "loan expenses this month", "food spending", "rent payments last month": a question about money.
        if (!asks && !Regex("\\d").containsMatchIn(q) &&
            Regex("^(my |the |all )?[a-z &]+ (expenses?|spending|spends|payments?)( (this|last|so far|today|yesterday)\\b.*)?$").matches(q)
        ) {
            categoryIn(q)?.let { return Question.Spent(periodIn(q) ?: AskPeriod.MONTH, it) }
        }
        // "tomorrow's meetings", "upcoming tasks", "my schedule this week" — no question word needed.
        if (!asks && AGENDA_SHORT.matches(q)) return agenda(q, today)
        // "when is my next meeting?", "is there any meeting tomorrow", "am I free on Friday"
        if (Regex("^(when|what time|is there|are there|any|anything|am i|do i have|have i got)\\b").containsMatchIn(q)) {
            agenda(q, today, strict = true)?.let { return it }
        }
        entries(q, today, asks)?.let { return it }
        if (!asks) return null
        val p = periodIn(q)
        return when {
            COMPARE.containsMatchIn(q) && !taskLike -> Question.Compare(p?.let { if (it == AskPeriod.LAST_WEEK) AskPeriod.WEEK else if (it == AskPeriod.LAST_MONTH) AskPeriod.MONTH else it } ?: AskPeriod.MONTH)
            TOP.containsMatchIn(q) -> Question.TopCategories(p ?: AskPeriod.MONTH)
            REPORT.containsMatchIn(q) && !taskLike -> Question.Summary(p ?: AskPeriod.WEEK)
            Regex("\\bbudget\\b").containsMatchIn(q) -> Question.BudgetLeft
            Regex("\\bbalance\\b|\\bhow much (money )?(do i have|is left|have i got)\\b").containsMatchIn(q) -> Question.Balance
            Regex("\\b(earn|earned|income|receive|received|made)\\b").containsMatchIn(q) ->
                Question.Earned(p ?: AskPeriod.MONTH, CategoryGuess.guess(TxType.INCOME, q).takeIf { it != "Other" })
            Regex("\\b(spend|spent|spending|expenses?|cost|payments?)\\b").containsMatchIn(q) -> categoryIn(q).let { cat -> Question.Spent(p ?: if (cat != null) AskPeriod.MONTH else AskPeriod.TODAY, cat) }
            // "how much on transport this month?"
            Regex("^how much\\b").containsMatchIn(q) && categoryIn(q) != null -> Question.Spent(p ?: AskPeriod.MONTH, categoryIn(q))
            AGENDA.containsMatchIn(q) && agenda(q, today) != null -> agenda(q, today)
            // "give me …", "show me …", "how …?" that we don't understand: explain instead of adding a task.
            Regex("^(give me|show me|tell me|how|what|what's|whats|which|where|can you|could you)\\b").containsMatchIn(q) && !taskLike -> Question.Help
            else -> null
        }
    }

    // ---- Single entries: "last expense on Saturday", "biggest expense this month" ----

    private val MONEY_WORD = Regex("\\b(spend|spent|spending|expenses?|paid|pay|payments?|purchases?|bought|buy|cost|transactions?|entry|entries|income|earned|received|got)\\b")
    private const val THING = "(expenses?|spends?|spending|payments?|purchases?|transactions?|entry|entries|income|credit|money in)"
    /** Up to two words between "last" and "expense" ("last food expense") — not "last month expenses". */
    private const val GAP = "(?:(?!(?:week|month|year|weekend|time|night)\\b)[a-z&]+\\s+){0,2}"
    private val PICK_LAST = Regex("\\b(last|latest|recent|most recent|newest|final)\\s+(one|$GAP$THING)\\b|\\b(last|latest) (thing|one) i (spent|paid|bought)\\b")
    private val PICK_FIRST = Regex("\\b(first|earliest)\\s+$GAP$THING\\b")
    private val PICK_BIG = Regex("\\b(biggest|largest|highest|most expensive|costliest|top|max(imum)?|big)\\s+$GAP$THING\\b")
    private val PICK_ALL = Regex("\\b(list|show|what were|which|all|each|every|items?|details?|entries|transactions)\\b|\\bwhat (did|have) i (spend|spent|pay|paid|buy|bought)\\b|\\bwhere did i spend\\b")

    /** A past day named in [q]: "saturday", "last friday", "17 oct", "oct 17", "on the 5th", "day before yesterday". */
    fun pastDayIn(q: String, today: LocalDate): LocalDate? {
        if (Regex("\\bday before yesterday\\b").containsMatchIn(q)) return today.minusDays(2)
        Regex("\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+(?:of\\s+)?($MONTH_ALT)[a-z]*\\b").find(q)?.let { m ->
            return monthDay(today, m.groupValues[2], m.groupValues[1].toInt())?.let { if (it.isAfter(today)) it.minusYears(1) else it }
        }
        Regex("\\b($MONTH_ALT)[a-z]*\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b").find(q)?.let { m ->
            return monthDay(today, m.groupValues[1], m.groupValues[2].toInt())?.let { if (it.isAfter(today)) it.minusYears(1) else it }
        }
        Regex("\\bthe\\s+(\\d{1,2})(?:st|nd|rd|th)\\b|\\bon\\s+(\\d{1,2})(?:st|nd|rd|th)\\b").find(q)?.let { m ->
            return pastDayOfMonth(today, (m.groupValues[1].ifEmpty { m.groupValues[2] }).toInt())
        }
        Regex("\\b(last |previous |past |this )?($WEEKDAY_ALT)('?s)?\\b").find(q)?.let { m ->
            val dow = weekday(m.groupValues[2]) ?: return null
            // "Saturday" = the most recent one (today if it's Saturday); "last Saturday" on a Saturday = a week ago.
            return if (m.groupValues[1].trim() in setOf("last", "previous", "past")) today.with(TemporalAdjusters.previous(dow))
            else today.with(TemporalAdjusters.previousOrSame(dow))
        }
        return null
    }

    private fun entries(q: String, today: LocalDate, asks: Boolean): Question? {
        if (!MONEY_WORD.containsMatchIn(q) || TASK_VERB.containsMatchIn(q) && !asks) return null
        if (FUTURE_HINT.containsMatchIn(q) && !Regex("\\b(last|previous|past)\\b").containsMatchIn(q) &&
            Regex("\\b(tomorrow|tonight|next)\\b").containsMatchIn(q)
        ) return null
        val pick = when {
            PICK_BIG.containsMatchIn(q) -> Question.Pick.BIGGEST
            PICK_FIRST.containsMatchIn(q) -> Question.Pick.FIRST
            PICK_LAST.containsMatchIn(q) -> Question.Pick.LAST
            else -> null
        }
        if (pick == null && !asks) return null
        val day = pastDayIn(q, today)
        if (pick == null && day == null) return null
        val income = Regex("\\b(income|earned|received|credit|credited|money in|got paid)\\b").containsMatchIn(q)
        val cat = Regex("\\b(?:on|for)\\s+([a-z &]+?)(?:\\s+(this|last|today|yesterday|in|on|so far)\\b|$)").findAll(q)
            .map { it.groupValues[1].trim() }
            .filter { pastDayIn(it, today) == null }
            .firstNotNullOfOrNull { CategoryGuess.guess(if (income) TxType.INCOME else TxType.EXPENSE, it).takeIf { g -> g != "Other" } }
        if (day != null) {
            return Question.Entries(day, day, dayLabel(day, today), pick ?: Question.Pick.ALL, income, cat)
        }
        val p = periodIn(q)
        if (p != null) {
            val r = p.range(today)
            return Question.Entries(LocalDate.ofEpochDay(r.first), LocalDate.ofEpochDay(r.last), p.label, pick ?: Question.Pick.ALL, income, cat)
        }
        // "last expense" with no day: any time; "biggest expense": this month.
        return if (pick == Question.Pick.BIGGEST) {
            Question.Entries(today.withDayOfMonth(1), today, AskPeriod.MONTH.label, pick, income, cat)
        } else {
            Question.Entries(today.minusYears(1), today, "", pick!!, income, cat)
        }
    }

    /** "today", "yesterday", "on Sat 17 Oct". */
    fun dayLabel(day: LocalDate, today: LocalDate): String = when (day) {
        today -> "today"
        today.minusDays(1) -> "yesterday"
        else -> "on " + day.format(java.time.format.DateTimeFormatter.ofPattern(if (day.year == today.year) "EEE d MMM" else "EEE d MMM yyyy", java.util.Locale.ENGLISH))
    }

    private val AGENDA = Regex(
        "\\b(tasks?|to ?dos?|todos|plans?|agenda|schedule|on my list|meetings?|mtgs?|events?|appointments?|calendar|calls|" +
            "holidays?|birthdays?|festivals?|occasions?|what'?s on|what is on|lined up|coming up|upcoming|planned|am i (free|busy)|anything on)\\b",
    )
    private val MEETING_WORD = Regex("\\b(meetings?|mtgs?|events?|appointments?|calendar|calls?|holidays?|birthdays?|festivals?|occasions?)\\b")
    /** Real meetings — not holidays or birthdays. */
    private val MEETING_ONLY = Regex("\\b(meetings?|mtgs?|appointments?|calls?)\\b")
    private val TASK_WORD = Regex("\\b(tasks?|to ?dos?|todos)\\b")
    private const val DAY_WORDS = "today|tonight|tomorrow|tmrw|tmr|day after tomorrow|this week|next week|upcoming|coming up|" +
        "monday|tuesday|wednesday|thursday|friday|saturday|sunday"
    private val AGENDA_SHORT = Regex(
        "^(my |the |all |any )?(($DAY_WORDS)('?s)? )?(tasks|meetings|events|appointments|schedule|agenda|plans|calendar|to ?dos|holidays|birthdays)" +
            "( (for|on|of|in))?( (the )?($DAY_WORDS))?$" +
            // "tomorrow meeting", "today's task": a day first, then one thing — a question, not a new task.
            "|^(my |the )?($DAY_WORDS)('?s)? (task|meeting|event|appointment|plan|schedule|to ?do)$",
    )

    /**
     * Which days and what kind of things an agenda question asks for. With [strict] (questions like
     * "when is …") it only answers generic ones — "when is my next meeting", not "when is my
     * dentist appointment", which is a search for that one task.
     */
    private fun agenda(q: String, today: LocalDate, strict: Boolean = false, force: Boolean = false): Question.Tasks? {
        if (!force && !AGENDA.containsMatchIn(q)) return null
        if (strict) {
            val rest = q.replace(Regex("^(when|what time|is there|are there|any|anything|am i|do i have|have i got)\\b"), " ")
                .replace(AGENDA, " ")
                .replace(Regex("\\b($DAY_WORDS|day after|next|first|this|week|on|for|in|at|is|are|my|the|a|an|any|i|have|got|do|scheduled|today'?s|tomorrow'?s|there|left|still|else|free|busy|set|added)\\b"), " ")
                .trim()
            if (rest.isNotEmpty()) return null
        }
        val meetings = MEETING_WORD.containsMatchIn(q) && !TASK_WORD.containsMatchIn(q)
        val events = meetings && !MEETING_ONLY.containsMatchIn(q)
        val namesDay = Regex("\\b(today|tonight|tomorrow|tmrw|tmr|week|$WEEKDAY_ALT)\\b").containsMatchIn(q)
        // "when is my next meeting", "what is my upcoming meeting" (one, not "meetings"): just the next one.
        val first = Regex("\\b(next|first)\\s+(meeting|mtg|event|appointment|call|task)\\b(?!s)").containsMatchIn(q) ||
            Regex("^when (is|'?s)\\b").containsMatchIn(q) && !namesDay ||
            Regex("^(what|which|tell me|show me)( is)? (my|the) (upcoming |coming )?(meeting|mtg|appointment|call|event)\\b(?!s)").containsMatchIn(q) && !namesDay
        val day = Regex("\\b($WEEKDAY_ALT)\\b").find(q)?.let { m ->
            weekday(m.groupValues[1])?.let { dow ->
                if (Regex("\\b(next|coming)\\s+${m.groupValues[1]}\\b").containsMatchIn(q)) today.with(TemporalAdjusters.next(dow))
                else today.with(TemporalAdjusters.nextOrSame(dow))
            }
        }
        return when {
            Regex("\\bday after tomorrow\\b").containsMatchIn(q) -> today.plusDays(2).let { Question.Tasks(it, it, meetings, events = events) }
            Regex("\\b(tomorrow|tmrw|tmr|tomo|tommorow|tomorow)'?s?\\b").containsMatchIn(q) -> today.plusDays(1).let { Question.Tasks(it, it, meetings, first, events) }
            Regex("\\b(today|tonight)'?s?\\b").containsMatchIn(q) -> Question.Tasks(today, today, meetings, first, events)
            Regex("\\bnext week\\b").containsMatchIn(q) -> today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).let { Question.Tasks(it, it.plusDays(6), meetings, first, events) }
            Regex("\\b(this|the) week\\b|\\brest of (the|this) week\\b").containsMatchIn(q) ->
                Question.Tasks(today, today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)), meetings, first, events)
            day != null -> Question.Tasks(day, day, meetings, first, events)
            first -> Question.Tasks(today, today.plusDays(30), meetings, true, events)
            Regex("\\b(upcoming|coming up|coming days|next few days|lined up|ahead|soon|later|planned)\\b").containsMatchIn(q) ->
                Question.Tasks(today, today.plusDays(6), meetings, events = events)
            else -> Question.Tasks(today, today, meetings, events = events)
        }
    }

    /**
     * Short follow-ups that only make sense after a previous question:
     * "what about last week?", "and food?", "this month?", "and tomorrow?".
     */
    private fun followUp(low: String, ctx: Question, today: LocalDate): Question? {
        val q = low.trim().trimEnd('?', '.', '!').trim()
        if (TASK_VERB.containsMatchIn(q) || Regex("\\d").containsMatchIn(q)) return null
        val lead = Regex("^(and|what about|how about|same for|also|then|ok|okay|now|and what about|what of)\\b").containsMatchIn(q)
        if (!lead && q.split(' ').size > 5) return null
        val p = periodIn(q)
        val cat = categoryIn(q)
        val tomorrow = Regex("\\btomorrow\\b").containsMatchIn(q)
        val wantsTasks = Regex("\\b(task|tasks|to ?do)\\b").containsMatchIn(q)
        val wantsIncome = Regex("\\b(income|earn|earned|received)\\b").containsMatchIn(q)
        val wantsTop = TOP.containsMatchIn(q)
        val wantsCompare = COMPARE.containsMatchIn(q)
        val wantsReport = REPORT.containsMatchIn(q)
        // After "what are my tasks…": "what are the upcoming task", "and this week?", "meetings on friday?"
        // are a new agenda question — keep tasks vs meetings from before unless it's said again.
        if (ctx is Question.Tasks && !wantsIncome && !wantsReport && !wantsTop && !wantsCompare &&
            !Regex("\\b(spend|spent|expenses?|money|balance|cost)\\b").containsMatchIn(q)
        ) {
            val sameTopic = wantsTasks || MEETING_WORD.containsMatchIn(q) || AGENDA.containsMatchIn(q) || tomorrow ||
                Regex("\\b(today|tonight|week|$WEEKDAY_ALT|day after|upcoming|coming up|next few days)\\b").containsMatchIn(q)
            val aboutApp = Regex("^(how|why|where|explain)\\b|\\b(tab|tabs|screen|page|button|setting|settings|feature|option)\\b").containsMatchIn(q)
            if (sameTopic && !aboutApp) {
                // "when is my dentist appointment" is still a search for one thing, not the agenda.
                val strict = Regex("^(when|what time|is there|are there|any|anything|am i|do i have|have i got)\\b").containsMatchIn(q)
                val a = agenda(q, today, strict = strict, force = !strict) ?: return null
                return if (!wantsTasks && !AGENDA.containsMatchIn(q)) a.copy(meetings = ctx.meetings, events = ctx.events) else a
            }
        }
        // After "last expense on Saturday": "and Sunday?", "what about 15 Oct?", "and yesterday?"
        if (ctx is Question.Entries && !wantsReport && !wantsTop && !wantsCompare && !wantsTasks) {
            val d = pastDayIn(q, today) ?: if (Regex("\\byesterday\\b").containsMatchIn(q)) today.minusDays(1) else if (Regex("\\btoday\\b").containsMatchIn(q)) today else null
            if (d != null) return ctx.copy(from = d, to = d, label = dayLabel(d, today), income = wantsIncome || ctx.income)
        }
        if (p == null && cat == null && !tomorrow && !wantsTasks && !wantsIncome && !wantsTop && !wantsCompare && !wantsReport) return null
        val ctxPeriod = when (ctx) {
            is Question.Spent -> ctx.period
            is Question.Earned -> ctx.period
            is Question.Summary -> ctx.period
            is Question.TopCategories -> ctx.period
            is Question.Compare -> ctx.period
            else -> AskPeriod.MONTH
        }
        val period = p ?: ctxPeriod
        return when {
            wantsTasks || tomorrow -> (if (tomorrow) today.plusDays(1) else today).let { d ->
                Question.Tasks(d, d, meetings = !wantsTasks && (ctx as? Question.Tasks)?.meetings == true)
            }
            wantsReport -> Question.Summary(period)
            wantsIncome -> Question.Earned(period)
            wantsTop -> Question.TopCategories(period)
            wantsCompare -> Question.Compare(period)
            cat != null -> Question.Spent(period, cat)
            else -> when (ctx) {
                is Question.Spent -> Question.Spent(period, ctx.category)
                is Question.Earned -> Question.Earned(period)
                is Question.Summary -> Question.Summary(period)
                is Question.TopCategories -> Question.TopCategories(period)
                is Question.Compare -> Question.Compare(period)
                is Question.Tasks -> null
                is Question.Entries -> Question.Spent(period, ctx.category)
                Question.Balance, Question.BudgetLeft, Question.Help -> Question.Spent(period, null)
            }
        }
    }

    // ---- Helpers ----

    data class Amount(val cents: Long, val range: IntRange, val marked: Boolean)

    private val CURRENCY = "aed|dhs?|dirhams?|rs\\.?|inr|rupees?|usd|sar|qar|omr|kwd|bhd|eur|gbp|[₹\$€£]"

    /** Finds the amount: "AED 1,250.50", "₹500", "45 dhs", "5k", or a plain number like "32". */
    fun findAmount(low: String): Amount? {
        val num = "(\\d{1,3}(?:,\\d{2,3})+(?:\\.\\d{1,2})?|\\d+(?:\\.\\d{1,2})?)"
        Regex("(?<![\\p{L}])($CURRENCY)\\s*$num").find(low)?.let { m ->
            return toCents(m.groupValues[2], 1)?.let { Amount(it, m.range, true) }
        }
        Regex("$num\\s*(k|aed|dhs?|dirhams?|rs|inr|rupees?|bucks|usd|dollars?|sar|riyals?|qar|omr|kwd|bhd|eur|euros?|gbp|pounds?)(?![\\p{L}])").find(low)?.let { m ->
            val mult = if (m.groupValues[2] == "k") 1000 else 1
            return toCents(m.groupValues[1], mult)?.let { Amount(it, m.range, true) }
        }
        val bare = Regex("(?<![\\p{L}\\d.,:/#])$num(?![\\p{L}\\d:/%])").findAll(low).toList()
        val m = bare.lastOrNull() ?: return null
        return toCents(m.groupValues[1], 1)?.let { Amount(it, m.range, false) }
    }

    private fun toCents(text: String, mult: Int): Long? = runCatching {
        BigDecimal(text.replace(",", "")).multiply(BigDecimal(mult)).setScale(2, RoundingMode.HALF_UP).unscaledValue().longValueExact()
    }.getOrNull()?.takeIf { it > 0 }

    private val EXPENSE_VERB = Regex("\\b(spent|spend|paid|pay for|bought|cost|costs|purchased|expense|lost|gave)\\b")
    private val INCOME_VERB = Regex("\\b(salary|received|receive|earned|earn|income|credited|bonus|refund|cashback|sold|got paid|freelance|dividend|borrowed)\\b|\\bgot\\b.*\\bfrom\\b")
    private val TASK_VERB = Regex(
        "^(call|email|mail|text|message|whatsapp|meet|meeting|visit|book|buy|pick|pickup|drop|send|finish|submit|clean|fix|check|read|write|" +
            "prepare|renew|cancel|ask|schedule|plan|go|take|bring|return|collect|order|apply|pay|study|learn|practice|wash|cook|water|feed|update|review)\\b",
    )
    private val PAYMENTS: List<Pair<Payment, Regex>> = listOf(
        Payment.WALLET to Regex("\\b(?:by|with|via|using|through|on)?\\s*(upi|gpay|google pay|phonepe|paytm|apple pay|samsung pay|wallet)\\b"),
        Payment.CARD to Regex("\\b(?:by|with|via|using|through|on)?\\s*(credit card|debit card|card|visa|mastercard|amex)\\b"),
        Payment.BANK to Regex("\\b(?:by|with|via|using|through)?\\s*(bank transfer|transfer|neft|imps|rtgs)\\b"),
        Payment.CASH to Regex("\\b(?:by|with|in|using)?\\s*(cash)\\b"),
    )

    private const val WEEKDAY_ALT = "monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tues|tue|wed|thurs|thur|thu|fri|sat|sun"
    private const val MONTH_ALT = "jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec"

    private fun weekday(word: String): DayOfWeek? = when (word.take(3)) {
        "mon" -> DayOfWeek.MONDAY
        "tue" -> DayOfWeek.TUESDAY
        "wed" -> DayOfWeek.WEDNESDAY
        "thu" -> DayOfWeek.THURSDAY
        "fri" -> DayOfWeek.FRIDAY
        "sat" -> DayOfWeek.SATURDAY
        "sun" -> DayOfWeek.SUNDAY
        else -> null
    }

    private fun monthDay(today: LocalDate, month: String, dom: Int): LocalDate? {
        val m = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec").indexOf(month.take(3)) + 1
        if (m == 0) return null
        return runCatching { LocalDate.of(today.year, m, dom) }.getOrNull()
    }

    private fun clock(h: Int, min: Int, pm: Boolean): LocalTime? {
        if (h !in 1..12 || min !in 0..59) return null
        val hour = when {
            pm && h < 12 -> h + 12
            !pm && h == 12 -> 0
            else -> h
        }
        return LocalTime.of(hour, min)
    }

    /** "the 5th" for a task: this month if still ahead, otherwise next month. */
    fun futureDayOfMonth(today: LocalDate, dom: Int): LocalDate? {
        if (dom !in 1..31) return null
        val thisMonth = today.withDayOfMonth(minOf(dom, today.lengthOfMonth()))
        if (!thisMonth.isBefore(today)) return thisMonth
        val next = today.plusMonths(1)
        return next.withDayOfMonth(minOf(dom, next.lengthOfMonth()))
    }

    /** "on the 5th" for money already spent: this month if it's passed, otherwise last month. */
    fun pastDayOfMonth(today: LocalDate, dom: Int): LocalDate? {
        if (dom !in 1..31) return null
        if (dom <= today.dayOfMonth) return today.withDayOfMonth(dom)
        val prev = today.minusMonths(1)
        return prev.withDayOfMonth(minOf(dom, prev.lengthOfMonth()))
    }

    private val FILLERS = setOf("on", "for", "at", "from", "to", "the", "a", "an", "my", "i", "in", "of", "by", "with", "and", "via", "some")

    private fun tidy(text: String, stripFillers: Boolean): String {
        var words = text.replace(Regex("\\s+"), " ").trim().trim(',', '.', ';', ':', '-', ' ').split(' ').filter { it.isNotBlank() }
        val dangling = setOf("at", "on", "by", "for", "to", "in", "from", "and", "with", "the")
        while (words.isNotEmpty() && words.last().lowercase() in dangling) words = words.dropLast(1)
        if (stripFillers) {
            while (words.isNotEmpty() && words.first().lowercase() in FILLERS) words = words.drop(1)
        }
        val out = words.joinToString(" ").trim(',', '.', ';', ':', '-', ' ')
        return out.replaceFirstChar { it.uppercase() }
    }

    /** Original text and its lower-case twin, edited together so both stay the same length. */
    private class Work(original: String) {
        private val orig = original.toCharArray()
        private val lowArr = CharArray(orig.size) { orig[it].lowercaseChar() }

        fun low(): String = String(lowArr)
        fun text(): String = String(orig)

        fun cut(range: IntRange) {
            for (i in range) if (i in orig.indices) {
                orig[i] = ' '
                lowArr[i] = ' '
            }
        }

        /** Removes the first match; [onMatch] sees it first. Returns true when something matched. */
        fun cutFirst(rx: Regex, onMatch: (MatchResult) -> Unit = {}): Boolean {
            val m = rx.find(low()) ?: return false
            onMatch(m)
            cut(m.range)
            return true
        }

        fun cutAll(rx: Regex): Boolean {
            val all = rx.findAll(low()).toList()
            all.forEach { cut(it.range) }
            return all.isNotEmpty()
        }
    }
}
