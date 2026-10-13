package com.allenpeter.dailytracker.data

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
) {

    suspend fun handle(
        input: String,
        source: String,
        defaultTaskDay: LocalDate? = LocalDate.now(),
        today: LocalDate = LocalDate.now(),
    ): AssistantReply {
        val heard = input.trim()
        val currency = settingsRepository.current().currencyCode
        fun money(c: Long) = Money.format(c, currency)

        // A pasted or shared bank SMS.
        if (heard.length > 40) {
            BankSms.parse(heard)?.let { sms ->
                val entity = TxEntity(
                    type = sms.type.name,
                    amountCents = sms.amountCents,
                    category = sms.category,
                    epochDay = today.toEpochDay(),
                    note = listOfNotNull(
                        sms.merchant,
                        if (sms.currency != null && sms.currency != currency) "${sms.currency} ${Money.plain(sms.amountCents)}" else null,
                    ).joinToString(" · "),
                    payment = sms.payment.name,
                    source = SmsCapture.SOURCE_SMS,
                    externalId = BankSms.fingerprint(null, heard, 0),
                )
                val id = repository.addFromSms(entity)
                    ?: return AssistantReply(heard, "That SMS was already added.", AssistantReply.Kind.ANSWER)
                val what = if (sms.type == TxType.INCOME) "income" else "expense"
                return AssistantReply(
                    heard = heard,
                    reply = "Added $what ${money(sms.amountCents)}" + (sms.merchant?.let { " · $it" } ?: "") + " · ${short(sms.type, sms.category)}",
                    kind = if (sms.type == TxType.INCOME) AssistantReply.Kind.INCOME else AssistantReply.Kind.EXPENSE,
                    undo = { repository.getTx(id)?.let { repository.deleteTx(it) } },
                    entryId = id,
                )
            }
        }

        return when (val r = SmartInput.parse(heard, today)) {
            SmartResult.Empty -> AssistantReply(heard, "Sorry, I didn't catch that. Try \"coffee 15\" or \"call mom tomorrow 6pm\".", AssistantReply.Kind.NOT_UNDERSTOOD)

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
                )
            }

            is SmartResult.AddMoney -> {
                val entity = TxEntity(
                    type = r.type.name,
                    amountCents = r.amountCents,
                    category = r.category,
                    epochDay = r.day.toEpochDay(),
                    note = r.note.take(MAX_NOTE),
                    payment = r.payment.name,
                    repeatRule = r.repeat.name,
                    source = source,
                )
                val id = repository.saveTx(entity, today)
                val what = if (r.type == TxType.INCOME) "income" else "expense"
                val extras = buildList {
                    add(short(r.type, r.category))
                    if (r.day != today) add(Dates.relativeDayLabel(r.day, today))
                    if (r.repeat != Repeat.NONE) add("repeats " + r.repeat.label.lowercase())
                }
                AssistantReply(
                    heard = heard,
                    reply = "Added $what ${money(r.amountCents)} · " + extras.joinToString(" · "),
                    kind = if (r.type == TxType.INCOME) AssistantReply.Kind.INCOME else AssistantReply.Kind.EXPENSE,
                    undo = { repository.getTx(id)?.let { repository.deleteTx(it) } },
                    entryId = id,
                )
            }

            is SmartResult.Ask -> AssistantReply(heard, answer(r.question, today, ::money), AssistantReply.Kind.ANSWER)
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
            val total = repository.earnedOnce(q.period.range(today))
            if (total == 0L) "No income logged ${q.period.label}." else "You received ${money(total)} ${q.period.label}."
        }
        Question.Balance -> "Your balance is ${money(repository.balanceOnce())} — everything in minus everything out."
        Question.BudgetLeft -> {
            val s = settingsRepository.current()
            val spent = repository.spentOnce(today.withDayOfMonth(1).toEpochDay()..today.toEpochDay())
            val b = BudgetStatus.of(s.budgetCents, spent, today)
            when {
                b == null -> "You haven't set a monthly budget yet. You can add one in Settings."
                b.leftCents >= 0 -> "${money(b.leftCents)} left this month — about ${money(b.perDayCents)} a day."
                else -> "You're ${money(-b.leftCents)} over this month's budget."
            }
        }
        is Question.Tasks -> {
            val open = repository.tasksOn(q.day, includeOpenPast = q.day == today).filter { !it.done }
            val label = if (q.day == today) "today" else Dates.relativeDayLabel(q.day, today).lowercase()
            when (open.size) {
                0 -> "Nothing left to do $label. Enjoy it!"
                1 -> "One task $label: ${open[0].text}."
                else -> {
                    val names = open.take(5).map { it.text }
                    val list = names.dropLast(1).joinToString(", ") + " and " + names.last()
                    "${open.size} tasks $label: $list" + if (open.size > 5) ", and more." else "."
                }
            }
        }
    }

    private fun short(type: TxType, category: String): String =
        Categories.find(type, category).short

    private companion object {
        const val MAX_TASK = 200
        const val MAX_NOTE = 120
    }
}
