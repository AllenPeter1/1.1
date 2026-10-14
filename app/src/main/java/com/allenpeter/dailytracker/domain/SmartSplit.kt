package com.allenpeter.dailytracker.domain

import java.time.LocalDate
import java.time.LocalTime

/**
 * One sentence, several things to do. Makes the assistant understand:
 *
 *  - "schedule a task tomorrow at 2 pm and 4 pm"     → 2 tasks (2 PM and 4 PM)
 *  - "standup at 9, 11 and 3 pm"                      → 3 tasks
 *  - "gym monday and wednesday 6am"                   → 2 tasks
 *  - "coffee 15 and taxi 30"                          → 2 expenses
 *  - "call mom at 5pm and pay bills tomorrow"         → 2 tasks
 *  - "buy bread and milk tomorrow"                    → still 1 task (no second date or amount)
 *
 * Works by first copying the sentence once per time / day, then splitting on "and", "," or "then"
 * only where each part is complete on its own (has an amount, a date or a time).
 */
object SmartSplit {

    private const val MAX = 6

    private const val CLOCK = "\\d{1,2}(?:[:.]\\d{2})?\\s*(?:am|pm|a\\.m\\.?|p\\.m\\.?)?"
    private const val JOIN = "\\s*(?:,\\s*and|,|and|&)\\s*"
    private val TIME_GROUP = Regex(
        "(?<![\\d.:/,])\\b(at\\s+)?$CLOCK(?:$JOIN(?:at\\s+)?$CLOCK)+(?![\\d/])",
        RegexOption.IGNORE_CASE,
    )
    private val TIME_ITEM = Regex("(\\d{1,2})(?:[:.](\\d{2}))?\\s*(am|pm|a\\.m\\.?|p\\.m\\.?)?", RegexOption.IGNORE_CASE)

    private const val DAY = "today|tomorrow|tmrw|monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tue|tues|wed|thu|thur|thurs|fri"
    private val DAY_GROUP = Regex(
        "\\b(every\\s+|each\\s+|on\\s+|this\\s+|next\\s+)?($DAY)\\b(?:$JOIN(?:on\\s+)?(?:$DAY)\\b)+",
        RegexOption.IGNORE_CASE,
    )
    private val DAY_ITEM = Regex("\\b($DAY)\\b", RegexOption.IGNORE_CASE)

    private val SEPARATOR = Regex("\\s*(?:,\\s*and then|,\\s*and|,\\s*then|;|,|\\band then\\b|\\bthen\\b|\\band also\\b|\\balso\\b|\\band\\b|&)\\s+", RegexOption.IGNORE_CASE)

    /** Everything said in [input], in order. One item for ordinary sentences and questions. */
    fun parseAll(
        input: String,
        today: LocalDate = LocalDate.now(),
        now: LocalTime = LocalTime.now(),
        context: Question? = null,
    ): List<SmartResult> {
        val whole = SmartInput.parse(input, today, now, context)
        if (whole is SmartResult.Ask || whole == SmartResult.Empty) return listOf(whole)

        val text = NumberWords.normalize(input.trim().replace(Regex("\\s+"), " "))
        val variants = expandTimes(text).flatMap(::expandDays).take(MAX)
        val results = variants.flatMap { splitItems(it, today, now) }.take(MAX)
        // Only use the split if every part became something to add.
        return if (results.size > 1 && results.all { it is SmartResult.AddTask || it is SmartResult.AddMoney }) results else listOf(whole)
    }

    /** "at 2 pm and 4 pm" → one copy with "at 2:00 pm", one with "at 4:00 pm". */
    internal fun expandTimes(text: String): List<String> {
        val m = TIME_GROUP.find(text) ?: return listOf(text)
        val items = TIME_ITEM.findAll(m.value).toList()
        val hasMeridiem = items.any { it.groupValues[3].isNotEmpty() }
        if (items.size < 2 || (!hasMeridiem && m.groups[1] == null)) return listOf(text)
        val times = items.mapIndexed { i, it ->
            val h = it.groupValues[1].toInt()
            val min = it.groupValues[2].ifEmpty { "00" }
            // "2 and 4 pm": an item without am/pm borrows it from the next one that has it, else the previous one.
            // Times are said in order, so "9, 11 and 3 pm" means 9 am, 11 am and 3 pm.
            val mer = it.groupValues[3].lowercase().ifEmpty {
                val next = items.drop(i + 1).firstOrNull { o -> o.groupValues[3].isNotEmpty() }
                val prev = items.take(i).lastOrNull { o -> o.groupValues[3].isNotEmpty() }
                when {
                    next != null -> {
                        val nm = next.groupValues[3].lowercase()
                        if (nm.startsWith("p") && h % 12 > next.groupValues[1].toInt() % 12) "am" else nm
                    }
                    prev != null -> {
                        val pm = prev.groupValues[3].lowercase()
                        if (pm.startsWith("a") && h % 12 < prev.groupValues[1].toInt() % 12) "pm" else pm
                    }
                    else -> ""
                }
            }
            if (mer.isNotEmpty() && h !in 1..12) return listOf(text)
            if (mer.isEmpty() && h !in 0..23) return listOf(text)
            if (mer.isEmpty()) "at $h" + (if (it.groupValues[2].isNotEmpty()) ":$min" else "") else "at $h:$min $mer"
        }
        if (times.toSet().size < 2) return listOf(text)
        val before = text.substring(0, m.range.first)
        val after = text.substring(m.range.last + 1)
        return times.flatMap { expandTimes("$before$it$after") }.take(MAX)
    }

    /** "gym monday and wednesday" → "gym monday", "gym wednesday" ("every …" is kept on each). */
    internal fun expandDays(text: String): List<String> {
        val m = DAY_GROUP.find(text) ?: return listOf(text)
        val prefix = m.groups[1]?.value.orEmpty()
        val days = DAY_ITEM.findAll(m.value).map { it.value }.toList().distinctBy { it.lowercase() }
        if (days.size < 2) return listOf(text)
        val before = text.substring(0, m.range.first)
        val after = text.substring(m.range.last + 1)
        return days.map { "$before$prefix$it$after" }
    }

    /**
     * Splits on "and" / "," / "then" — but a part only stands alone once it's complete (an
     * amount, a date or a time). Incomplete parts stay joined: "buy bread and milk tomorrow".
     */
    private fun splitItems(text: String, today: LocalDate, now: LocalTime): List<SmartResult> {
        val pieces = mutableListOf<String>()
        val joins = mutableListOf<String>()
        var last = 0
        SEPARATOR.findAll(text).forEach { sep ->
            pieces += text.substring(last, sep.range.first)
            joins += sep.value
            last = sep.range.last + 1
        }
        pieces += text.substring(last)
        val single = SmartInput.parse(text, today, now)
        if (pieces.size < 2) return listOf(single)

        val groups = mutableListOf<String>()
        var current = ""
        var joinBefore = ""
        pieces.forEachIndexed { i, piece ->
            if (current.isEmpty()) {
                current = piece
                joinBefore = if (i > 0) joins[i - 1] else ""
            } else {
                current = current + joins[i - 1] + piece
            }
            if (complete(SmartInput.parse(current, today, now))) {
                groups += current
                current = ""
            }
        }
        if (current.isNotBlank()) {
            // A leftover without its own date or amount belongs with the part before it.
            if (groups.isEmpty()) return listOf(single)
            groups[groups.lastIndex] = groups.last() + joinBefore + current
        }
        if (groups.size < 2) return listOf(single)
        return groups.map { SmartInput.parse(it, today, now) }
    }

    private fun complete(r: SmartResult): Boolean = when (r) {
        is SmartResult.AddMoney -> true
        is SmartResult.AddTask -> r.day != null || r.time != null
        else -> false
    }
}
