package com.allenpeter.dailytracker.data

import android.content.ContentResolver
import android.net.Uri
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.Csv
import com.allenpeter.dailytracker.domain.Dates
import com.allenpeter.dailytracker.domain.Money
import com.allenpeter.dailytracker.domain.Payment
import com.allenpeter.dailytracker.domain.Repeat
import com.allenpeter.dailytracker.domain.Period
import com.allenpeter.dailytracker.domain.TxType
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Exports (CSV), backs up and restores (JSON) through files the user picks with the system
 * file picker — no storage permission and no internet needed.
 */
class BackupManager(
    private val contentResolver: ContentResolver,
    private val repository: TrackerRepository,
    private val settingsRepository: SettingsRepository,
) {

    /** Daybook entries as CSV. Returns the number of rows written. */
    suspend fun exportCsv(uri: Uri): Int = exportExcel(uri, tasks = false, money = true)

    suspend fun exportTasksCsv(uri: Uri): Int = exportExcel(uri, tasks = true, money = false)

    /**
     * One export for Excel / Google Sheets. Tick tasks, money, or both:
     *  - tasks only  -> task columns, date by date
     *  - money only  -> money columns, date by date
     *  - both        -> one sheet with a "Kind" column (Task / Money), date by date, so each
     *                   day shows its tasks and its spending together.
     * Oldest date first; tasks with no date go at the end. Returns the number of rows written.
     */
    suspend fun exportExcel(uri: Uri, tasks: Boolean, money: Boolean): Int = withContext(Dispatchers.IO) {
        require(tasks || money)
        val zone = java.time.ZoneId.systemDefault()
        val timeFmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
        fun stamp(ms: Long?): String = ms?.takeIf { it > 0 }?.let {
            java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime().let { d -> Dates.iso(d.toLocalDate()) + " " + d.format(timeFmt) }
        } ?: ""
        val currency = settingsRepository.settings.first().currencyCode

        // One row of the sheet before it is cut to the chosen columns.
        class Row(val day: Long?, val rank: Int, val order: Long, val cols: Map<String, String>)
        val out = ArrayList<Row>()

        if (tasks) {
            repository.allTasksOnce().forEach { t ->
                val repeat = com.allenpeter.dailytracker.domain.RepeatRule.parse(t.repeatRule)
                out += Row(
                    t.epochDay,
                    0,
                    t.remindAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalTime().toSecondOfDay().toLong() } ?: 86_400L,
                    mapOf(
                        "Time" to (t.remindAt?.let { java.time.Instant.ofEpochMilli(it).atZone(zone).toLocalTime().format(timeFmt) } ?: ""),
                        "Kind" to "Task",
                        "Task" to t.text,
                        "Status" to if (t.done) "Done" else "Open",
                        "Done at" to stamp(t.doneAt),
                        "Tag" to t.listName.orEmpty(),
                        "Repeat" to if (repeat.repeats) repeat.label else "",
                        "Steps" to com.allenpeter.dailytracker.domain.Checklist.progress(t.checklist).orEmpty(),
                        "Notes" to t.notes.orEmpty(),
                        "Important" to if (t.important) "Yes" else "",
                        "Added on" to stamp(t.createdAt),
                    ),
                )
            }
        }
        if (money) {
            repository.allTxOnce().forEach { t ->
                val type = TxType.fromName(t.type)
                out += Row(
                    t.epochDay,
                    1, // after the day's tasks, in the order they were added
                    t.createdAt,
                    mapOf(
                        "Kind" to "Money",
                        "Type" to type.label,
                        "Category" to t.category,
                        "Amount" to (if (type == TxType.EXPENSE) "-" else "") + Money.plain(t.amountCents),
                        "Currency" to (t.currency ?: currency),
                        "Paid with" to Payment.fromName(t.payment).let { if (it == Payment.UNSET) "" else it.label },
                        "Notes" to t.note,
                        "Added on" to stamp(t.createdAt),
                    ),
                )
            }
        }

        val header = when {
            tasks && money -> listOf("Date", "Kind", "Time", "Task", "Status", "Done at", "Tag", "Type", "Category", "Amount", "Currency", "Paid with", "Repeat", "Steps", "Important", "Notes", "Added on")
            tasks -> listOf("Date", "Time", "Task", "Status", "Done at", "Tag", "Repeat", "Steps", "Notes", "Important", "Added on")
            else -> listOf("Date", "Type", "Category", "Amount", "Currency", "Notes", "Paid with")
        }
        val rows = out
            .sortedWith(compareBy<Row>({ it.day == null }, { it.day ?: 0L }, { it.rank }, { it.order }))
            .map { r ->
                val date = r.day?.let { Dates.iso(LocalDate.ofEpochDay(it)) } ?: "No date"
                header.map { h -> if (h == "Date") date else r.cols[h].orEmpty() }
            }
        writeText(uri, Csv.build(header, rows))
        rows.size
    }

    /** Full backup of tasks, Daybook entries and settings. Returns the number of items saved. */
    suspend fun backup(uri: Uri): Int = withContext(Dispatchers.IO) {
        val settings = settingsRepository.settings.first()
        val tasks = repository.allTasksOnce()
        val txs = repository.allTxOnce()
        val json = JSONObject().apply {
            put("app", APP_ID)
            put("formatVersion", FORMAT_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("settings", JSONObject().apply {
                put("currencyCode", settings.currencyCode)
                put("themeMode", settings.themeMode.name)
                put("period", settings.period.name)
                put("accent", settings.accent.name)
                put("budgetCents", settings.budgetCents)
                put("dailyCheckIn", settings.dailyCheckIn)
                put("checkInMinutes", settings.checkInMinutes)
                put("categoryBudgets", com.allenpeter.dailytracker.domain.CategoryBudgets.encode(settings.categoryBudgets))
                put("goals", com.allenpeter.dailytracker.domain.Goals.encode(settings.goals))
                put("learnedCategories", com.allenpeter.dailytracker.domain.LearnedCategories.encode(settings.learnedCategories))
            })
            put("tasks", JSONArray().apply {
                tasks.forEach { t ->
                    put(JSONObject().apply {
                        put("id", t.id)
                        put("text", t.text)
                        put("epochDay", t.epochDay ?: JSONObject.NULL)
                        put("done", t.done)
                        put("createdAt", t.createdAt)
                        put("remindAt", t.remindAt ?: JSONObject.NULL)
                        put("repeat", t.repeatRule)
                        put("important", t.important)
                        put("notes", t.notes ?: JSONObject.NULL)
                        put("checklist", t.checklist ?: JSONObject.NULL)
                        put("list", t.listName ?: JSONObject.NULL)
                        put("doneAt", t.doneAt ?: JSONObject.NULL)
                    })
                }
            })
            put("transactions", JSONArray().apply {
                txs.forEach { t ->
                    put(JSONObject().apply {
                        put("id", t.id)
                        put("type", t.type)
                        put("amountCents", t.amountCents)
                        put("category", t.category)
                        put("epochDay", t.epochDay)
                        put("note", t.note)
                        put("createdAt", t.createdAt)
                        put("payment", t.payment)
                        put("repeat", t.repeatRule)
                        put("repeatNext", t.repeatNext ?: JSONObject.NULL)
                        put("source", t.source ?: JSONObject.NULL)
                        put("externalId", t.externalId ?: JSONObject.NULL)
                        put("currency", t.currency ?: JSONObject.NULL)
                    })
                }
            })
        }
        val password = settings.backupPassword
        if (password.isNullOrBlank()) {
            writeText(uri, json.toString(2))
        } else {
            // Password-protected: only someone with the password can read it.
            val sealed = com.allenpeter.dailytracker.domain.BackupCrypto.seal(json.toString(), password)
            writeText(
                uri,
                JSONObject().apply {
                    put("app", APP_ID)
                    put("formatVersion", FORMAT_VERSION)
                    put("encrypted", true)
                    put("salt", sealed.salt)
                    put("iv", sealed.iv)
                    put("data", sealed.data)
                }.toString(2),
            )
        }
        tasks.size + txs.size
    }

    /**
     * Replaces all data with the backup's content. The whole file is parsed before anything is
     * deleted, so a damaged file leaves existing data untouched. Returns the number of items restored.
     */
    suspend fun restore(uri: Uri, password: String? = null): Int = withContext(Dispatchers.IO) {
        val text = contentResolver.openInputStream(uri)?.use { it.bufferedReader(Charsets.UTF_8).readText() }
            ?: throw BackupException("Couldn't open the selected file.")
        val outer = runCatching { JSONObject(text) }.getOrElse { throw BackupException("This isn't a Daysum backup file.") }
        if (outer.optString("app") != APP_ID) throw BackupException("This isn't a Daysum backup file.")
        val root = if (outer.optBoolean("encrypted", false)) {
            if (password.isNullOrEmpty()) throw BackupPasswordNeeded(wrong = false)
            val plain = try {
                com.allenpeter.dailytracker.domain.BackupCrypto.open(
                    com.allenpeter.dailytracker.domain.BackupCrypto.Sealed(outer.optString("salt"), outer.optString("iv"), outer.optString("data")),
                    password,
                )
            } catch (e: com.allenpeter.dailytracker.domain.BackupCrypto.WrongPassword) {
                throw BackupPasswordNeeded(wrong = true)
            } catch (e: IllegalArgumentException) {
                throw BackupException("The backup file is damaged and couldn't be read.")
            }
            runCatching { JSONObject(plain) }.getOrElse { throw BackupException("The backup file is damaged and couldn't be read.") }
        } else {
            outer
        }
        if (root.optInt("formatVersion", 0) > FORMAT_VERSION) {
            throw BackupException("This backup was made by a newer version of the app. Update the app and try again.")
        }
        val parsed = runCatching {
            val tasks = root.optJSONArray("tasks")?.let { arr ->
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    TaskEntity(
                        id = o.getLong("id"),
                        text = o.getString("text"),
                        epochDay = if (o.isNull("epochDay")) null else o.getLong("epochDay"),
                        done = o.optBoolean("done", false),
                        createdAt = o.optLong("createdAt", 0L),
                        remindAt = if (o.isNull("remindAt")) null else o.optLong("remindAt"),
                        repeatRule = com.allenpeter.dailytracker.domain.RepeatRule.parse(o.optString("repeat")).encode(),
                        important = o.optBoolean("important", false),
                        notes = o.optStringOrNull("notes"),
                        checklist = o.optStringOrNull("checklist"),
                        listName = o.optStringOrNull("list"),
                        doneAt = if (!o.has("doneAt") || o.isNull("doneAt")) null else o.optLong("doneAt"),
                    )
                }
            } ?: emptyList()
            val txs = root.optJSONArray("transactions")?.let { arr ->
                List(arr.length()) { i ->
                    val o = arr.getJSONObject(i)
                    TxEntity(
                        id = o.getLong("id"),
                        type = TxType.fromName(o.optString("type")).name,
                        amountCents = o.getLong("amountCents"),
                        category = o.optString("category", "Other"),
                        epochDay = o.getLong("epochDay"),
                        note = o.optString("note", ""),
                        createdAt = o.optLong("createdAt", 0L),
                        payment = Payment.fromName(o.optString("payment")).name,
                        repeatRule = Repeat.fromName(o.optString("repeat")).name,
                        repeatNext = if (o.isNull("repeatNext")) null else o.optLong("repeatNext"),
                        source = o.optStringOrNull("source"),
                        externalId = o.optStringOrNull("externalId"),
                        currency = o.optStringOrNull("currency"),
                    )
                }
            } ?: emptyList()
            tasks to txs
        }.getOrElse { throw BackupException("The backup file is damaged and couldn't be read.") }

        repository.replaceAll(parsed.first, parsed.second)
        root.optJSONObject("settings")?.let { s ->
            settingsRepository.restore(
                AppSettings(
                    currencyCode = s.optString("currencyCode", SettingsRepository.defaultCurrencyCode()),
                    themeMode = runCatching { ThemeMode.valueOf(s.optString("themeMode")) }.getOrDefault(ThemeMode.SYSTEM),
                    period = Period.fromName(s.optString("period")),
                    accent = runCatching { Accent.valueOf(s.optString("accent")) }.getOrDefault(Accent.BLUE),
                    budgetCents = s.optLong("budgetCents", 0L),
                    dailyCheckIn = s.optBoolean("dailyCheckIn", false),
                    checkInMinutes = s.optInt("checkInMinutes", 21 * 60),
                    categoryBudgets = com.allenpeter.dailytracker.domain.CategoryBudgets.decode(s.optString("categoryBudgets", "")),
                    goals = com.allenpeter.dailytracker.domain.Goals.decode(s.optString("goals", "")),
                    learnedCategories = com.allenpeter.dailytracker.domain.LearnedCategories.decode(s.optString("learnedCategories", "")),
                ),
            )
        }
        parsed.first.size + parsed.second.size
    }

    private fun writeText(uri: Uri, text: String) {
        // "wt" truncates; some cloud providers only accept "w" (fine, the file is brand new).
        val stream = runCatching { contentResolver.openOutputStream(uri, "wt") }.getOrNull()
            ?: contentResolver.openOutputStream(uri, "w")
            ?: throw BackupException("Couldn't write to the selected location.")
        stream.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
    }

    companion object {
        const val APP_ID = "daily-tracker"
        /** 4 = version 2.0 (budgets per category, goals, password-protected backups). Older files still restore. */
        const val FORMAT_VERSION = 4
    }
}

open class BackupException(message: String) : Exception(message)

/** The backup is password-protected: ask for the password (again, if [wrong]). */
class BackupPasswordNeeded(val wrong: Boolean) :
    BackupException(if (wrong) "That password doesn't open this backup. Try again." else "This backup is protected with a password.")

private fun JSONObject.optStringOrNull(key: String): String? =
    if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }
