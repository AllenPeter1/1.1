package com.allenpeter.dailytracker.domain

import java.util.Locale

/**
 * Small money plans kept in settings (no database change needed): budgets per category, savings
 * goals, and categories Daysum learned from the user's own corrections.
 * Stored as plain text lines; the codecs here are pure Kotlin so they're unit-tested.
 */

/** Text-safe fields: tabs, new lines and backslashes are escaped. */
internal object Lines {
    fun esc(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
    fun unesc(s: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                out.append(
                    when (s[i + 1]) {
                        't' -> '\t'
                        'n' -> '\n'
                        else -> s[i + 1]
                    },
                )
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    fun encode(rows: List<List<String>>): String = rows.joinToString("\n") { r -> r.joinToString("\t") { esc(it) } }
    fun decode(text: String?): List<List<String>> =
        text.orEmpty().split('\n').filter { it.isNotBlank() }.map { line -> line.split('\t').map(::unesc) }
}

/** Monthly limits per expense category, e.g. Food & Dining → 1,500. */
object CategoryBudgets {
    fun encode(map: Map<String, Long>): String = Lines.encode(map.filterValues { it > 0 }.map { (k, v) -> listOf(k, v.toString()) })
    fun decode(text: String?): Map<String, Long> =
        Lines.decode(text).mapNotNull { r -> r.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { r[0] to it } }.toMap()

    data class Status(val category: String, val limitCents: Long, val spentCents: Long) {
        val fraction: Float get() = if (limitCents <= 0) 0f else (spentCents.toFloat() / limitCents).coerceIn(0f, 1f)
        val leftCents: Long get() = limitCents - spentCents
        val level: BudgetLevel get() = when {
            spentCents > limitCents -> BudgetLevel.OVER
            spentCents * 100 >= limitCents * 80 -> BudgetLevel.WARNING
            else -> BudgetLevel.OK
        }
    }

    fun statuses(limits: Map<String, Long>, spentByCategory: Map<String, Long>): List<Status> =
        limits.map { (cat, limit) -> Status(cat, limit, spentByCategory[cat] ?: 0L) }
            .sortedByDescending { it.spentCents.toDouble() / it.limitCents }
}

/** A savings goal: "New phone — 1,200 of 3,000". Money put aside is tracked here, not as spending. */
data class Goal(val id: Long, val name: String, val targetCents: Long, val savedCents: Long = 0) {
    val fraction: Float get() = if (targetCents <= 0) 0f else (savedCents.toFloat() / targetCents).coerceIn(0f, 1f)
    val done: Boolean get() = targetCents in 1..savedCents
    val leftCents: Long get() = (targetCents - savedCents).coerceAtLeast(0)
}

object Goals {
    fun encode(goals: List<Goal>): String =
        Lines.encode(goals.map { listOf(it.id.toString(), it.name, it.targetCents.toString(), it.savedCents.toString()) })

    fun decode(text: String?): List<Goal> = Lines.decode(text).mapNotNull { r ->
        val id = r.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        val target = r.getOrNull(2)?.toLongOrNull() ?: return@mapNotNull null
        Goal(id, r.getOrNull(1).orEmpty().ifBlank { "Goal" }, target, r.getOrNull(3)?.toLongOrNull() ?: 0)
    }
}

/**
 * Categories learned from the user: if they change "petrol" from Other to Transport once,
 * "petrol" goes to Transport from then on. Keyed by the first meaningful word of the note.
 */
object LearnedCategories {
    private val SKIP = setOf("the", "a", "an", "for", "to", "at", "on", "in", "of", "and", "my", "with", "from", "paid", "bought", "buy", "spent")
    private const val MAX = 300

    /** The word that identifies an entry: "Petrol at ENOC" → "petrol". */
    fun keyOf(note: String): String? =
        note.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+"))
            .firstOrNull { it.length >= 3 && it !in SKIP && !it.all(Char::isDigit) }

    fun encode(map: Map<String, String>): String = Lines.encode(map.entries.toList().takeLast(MAX).map { listOf(it.key, it.value) })
    fun decode(text: String?): Map<String, String> = Lines.decode(text).mapNotNull { r -> r.getOrNull(1)?.let { r[0] to it } }.toMap()

    /** A learned category for [note], or null. */
    fun lookup(map: Map<String, String>, note: String): String? = keyOf(note)?.let { map[it] }
}
