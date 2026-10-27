package com.allenpeter.dailytracker.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import com.allenpeter.dailytracker.data.db.AppDatabase
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.BackupFrequency
import com.allenpeter.dailytracker.domain.Streak
import com.allenpeter.dailytracker.domain.Period
import com.allenpeter.dailytracker.domain.ReminderTimes
import com.allenpeter.dailytracker.domain.Repeat
import com.allenpeter.dailytracker.domain.TxType
import com.allenpeter.dailytracker.domain.Payment
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.util.Currency
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) { SYSTEM("Auto"), LIGHT("Light"), DARK("Dark") }

/** Accent colour choices; the actual colours live in ui/theme/Theme.kt. Stored by name. */
enum class Accent(val label: String) { BLUE("Blue"), GREEN("Green"), ORANGE("Orange"), ROSE("Rose"), VIOLET("Violet") }

data class AppSettings(
    val currencyCode: String,
    val themeMode: ThemeMode,
    val period: Period,
    val accent: Accent = Accent.BLUE,
    /** Monthly spending limit in cents; 0 = no budget. */
    val budgetCents: Long = 0,
    /** Evening "did you log today's spending?" nudge. */
    val dailyCheckIn: Boolean = false,
    /** Minutes after midnight for the daily check-in (21:00 by default). */
    val checkInMinutes: Int = 21 * 60,
    /** Ask for fingerprint / screen lock when opening the app. */
    val appLock: Boolean = false,
    /** First-run welcome finished. */
    val onboarded: Boolean = false,
    /** Vibrate on taps, saves and deletes. */
    val haptics: Boolean = true,
    /** The backup file the user picked (Google Drive, phone storage …), as a content:// URI. */
    val backupUri: String? = null,
    val backupFrequency: BackupFrequency = BackupFrequency.OFF,
    /** When the last backup to [backupUri] finished; 0 = never. */
    val lastBackupAt: Long = 0L,
    val lastBackupItems: Int = 0,
    /** Why the last automatic backup failed, or null if it worked. */
    val backupError: String? = null,
    /** Add money automatically from bank / card / UPI SMS (needs SMS permission). */
    val smsAuto: Boolean = false,
    /** The voice assistant reads its answers aloud. */
    val speakReplies: Boolean = true,
    /** Voice chosen in Settings (TextToSpeech voice name); null = best one available. */
    val voiceName: String? = null,
    /** 1.0 = the engine's normal pace. */
    val speechRate: Float = Speaker.DEFAULT_RATE,
    /** Sunday-evening summary notification. */
    val weeklySummary: Boolean = true,
    /** Notify at 80% and 100% of the monthly budget. */
    val budgetAlerts: Boolean = true,
    val streak: Streak = Streak.NONE,
    /** Monthly limits per expense category (category name → cents). */
    val categoryBudgets: Map<String, Long> = emptyMap(),
    val goals: List<com.allenpeter.dailytracker.domain.Goal> = emptyList(),
    /** Categories learned from the user's corrections (word → category). */
    val learnedCategories: Map<String, String> = emptyMap(),
    /** When set, backups are encrypted with this password. Kept only on this phone. */
    val backupPassword: String? = null,
) {
    val checkInTime: LocalTime get() = LocalTime.of(checkInMinutes / 60, checkInMinutes % 60)
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val currency = stringPreferencesKey("currency_code")
        val theme = stringPreferencesKey("theme_mode")
        val period = stringPreferencesKey("daybook_period")
        val accent = stringPreferencesKey("accent")
        val budget = longPreferencesKey("budget_cents")
        val checkIn = booleanPreferencesKey("daily_check_in")
        val checkInMinutes = intPreferencesKey("check_in_minutes")
        val appLock = booleanPreferencesKey("app_lock")
        val onboarded = booleanPreferencesKey("onboarded")
        val haptics = booleanPreferencesKey("haptics")
        val backupUri = stringPreferencesKey("backup_uri")
        val backupFrequency = stringPreferencesKey("backup_frequency")
        val lastBackupAt = longPreferencesKey("backup_last_at")
        val lastBackupItems = intPreferencesKey("backup_last_items")
        val backupError = stringPreferencesKey("backup_error")
        val smsAuto = booleanPreferencesKey("sms_auto")
        val speakReplies = booleanPreferencesKey("speak_replies")
        val voiceName = stringPreferencesKey("voice_name")
        val speechRate = floatPreferencesKey("speech_rate")
        val weeklySummary = booleanPreferencesKey("weekly_summary")
        val budgetAlerts = booleanPreferencesKey("budget_alerts")
        val streakCurrent = intPreferencesKey("streak_current")
        val streakBest = intPreferencesKey("streak_best")
        val streakLast = longPreferencesKey("streak_last_day")
        val budgetAlertSent = stringPreferencesKey("budget_alert_sent")
        val categoryBudgets = stringPreferencesKey("category_budgets")
        val goals = stringPreferencesKey("goals")
        val learned = stringPreferencesKey("learned_categories")
        val backupPassword = stringPreferencesKey("backup_password")
    }

    val settings: Flow<AppSettings> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            AppSettings(
                currencyCode = p[Keys.currency] ?: defaultCurrencyCode(),
                themeMode = p[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
                period = Period.fromName(p[Keys.period]),
                accent = p[Keys.accent]?.let { runCatching { Accent.valueOf(it) }.getOrNull() } ?: Accent.BLUE,
                budgetCents = 0L, // Daysum no longer uses budgets
                dailyCheckIn = p[Keys.checkIn] ?: false,
                checkInMinutes = p[Keys.checkInMinutes] ?: (21 * 60),
                appLock = p[Keys.appLock] ?: false,
                // People upgrading from 1.0 already have a currency saved: don't show them the welcome.
                onboarded = p[Keys.onboarded] ?: (p[Keys.currency] != null),
                haptics = true, // always on (the Vibration switch was removed)
                backupUri = p[Keys.backupUri],
                backupFrequency = BackupFrequency.fromName(p[Keys.backupFrequency]),
                lastBackupAt = p[Keys.lastBackupAt] ?: 0L,
                lastBackupItems = p[Keys.lastBackupItems] ?: 0,
                backupError = p[Keys.backupError],
                smsAuto = p[Keys.smsAuto] ?: false,
                // The Sunday summary and budget alerts are always on; talking back is the user's choice (Yes by default).
                speakReplies = p[Keys.speakReplies] ?: true,
                // One clear voice at a brisk pace for everyone (the voice picker was removed).
                voiceName = null,
                speechRate = Speaker.DEFAULT_RATE,
                weeklySummary = true,
                budgetAlerts = true,
                streak = Streak(p[Keys.streakCurrent] ?: 0, p[Keys.streakBest] ?: 0, p[Keys.streakLast] ?: Streak.NONE.lastDay),
                categoryBudgets = com.allenpeter.dailytracker.domain.CategoryBudgets.decode(p[Keys.categoryBudgets]),
                goals = com.allenpeter.dailytracker.domain.Goals.decode(p[Keys.goals]),
                learnedCategories = com.allenpeter.dailytracker.domain.LearnedCategories.decode(p[Keys.learned]),
                backupPassword = p[Keys.backupPassword]?.ifBlank { null },
            )
        }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setCurrency(code: String) = context.dataStore.edit { it[Keys.currency] = code }
    suspend fun setThemeMode(mode: ThemeMode) = context.dataStore.edit { it[Keys.theme] = mode.name }
    suspend fun setPeriod(period: Period) = context.dataStore.edit { it[Keys.period] = period.name }
    suspend fun setAccent(accent: Accent) = context.dataStore.edit { it[Keys.accent] = accent.name }
    suspend fun setBudget(cents: Long) = context.dataStore.edit { it[Keys.budget] = cents.coerceAtLeast(0) }
    suspend fun setDailyCheckIn(on: Boolean) = context.dataStore.edit { it[Keys.checkIn] = on }
    suspend fun setCheckInMinutes(minutes: Int) = context.dataStore.edit { it[Keys.checkInMinutes] = minutes.coerceIn(0, 24 * 60 - 1) }
    suspend fun setAppLock(on: Boolean) = context.dataStore.edit { it[Keys.appLock] = on }
    suspend fun setHaptics(on: Boolean) = context.dataStore.edit { it[Keys.haptics] = on }

    suspend fun setBackupLocation(uri: String?) = context.dataStore.edit {
        if (uri == null) it.remove(Keys.backupUri) else it[Keys.backupUri] = uri
        it.remove(Keys.backupError)
    }
    suspend fun setBackupFrequency(f: BackupFrequency) = context.dataStore.edit { it[Keys.backupFrequency] = f.name }
    suspend fun recordBackup(at: Long, items: Int) = context.dataStore.edit {
        it[Keys.lastBackupAt] = at
        it[Keys.lastBackupItems] = items
        it.remove(Keys.backupError)
    }
    suspend fun setSmsAuto(on: Boolean) = context.dataStore.edit { it[Keys.smsAuto] = on }
    suspend fun setSpeakReplies(on: Boolean) = context.dataStore.edit { it[Keys.speakReplies] = on }
    suspend fun setVoice(name: String?, rate: Float) = context.dataStore.edit {
        if (name == null) it.remove(Keys.voiceName) else it[Keys.voiceName] = name
        it[Keys.speechRate] = rate
    }
    suspend fun setWeeklySummary(on: Boolean) = context.dataStore.edit { it[Keys.weeklySummary] = on }
    suspend fun setBudgetAlerts(on: Boolean) = context.dataStore.edit { it[Keys.budgetAlerts] = on }

    /** Counts today towards the streak (no-op if already counted). */
    suspend fun markActive(today: Long) = context.dataStore.edit { p ->
        val old = Streak(p[Keys.streakCurrent] ?: 0, p[Keys.streakBest] ?: 0, p[Keys.streakLast] ?: Streak.NONE.lastDay)
        val next = old.mark(today)
        if (next != old) {
            p[Keys.streakCurrent] = next.current
            p[Keys.streakBest] = next.best
            p[Keys.streakLast] = next.lastDay
        }
    }

    /** Returns true the first time [key] (e.g. "2026-10:80") is seen, so each alert fires once. */
    suspend fun setBackupPassword(password: String?) = context.dataStore.edit {
        if (password.isNullOrBlank()) it.remove(Keys.backupPassword) else it[Keys.backupPassword] = password
    }

    suspend fun setCategoryBudget(category: String, cents: Long) = context.dataStore.edit { p ->
        val map = com.allenpeter.dailytracker.domain.CategoryBudgets.decode(p[Keys.categoryBudgets]).toMutableMap()
        if (cents > 0) map[category] = cents else map.remove(category)
        p[Keys.categoryBudgets] = com.allenpeter.dailytracker.domain.CategoryBudgets.encode(map)
    }

    /** Adds or replaces a goal (matched by id). */
    suspend fun saveGoal(goal: com.allenpeter.dailytracker.domain.Goal) = context.dataStore.edit { p ->
        val list = com.allenpeter.dailytracker.domain.Goals.decode(p[Keys.goals]).filter { it.id != goal.id } + goal
        p[Keys.goals] = com.allenpeter.dailytracker.domain.Goals.encode(list.sortedBy { it.id })
    }

    suspend fun deleteGoal(id: Long) = context.dataStore.edit { p ->
        p[Keys.goals] = com.allenpeter.dailytracker.domain.Goals.encode(com.allenpeter.dailytracker.domain.Goals.decode(p[Keys.goals]).filter { it.id != id })
    }

    /** Remembers that entries starting with this word belong in [category]. */
    suspend fun learnCategory(note: String, category: String) {
        val key = com.allenpeter.dailytracker.domain.LearnedCategories.keyOf(note) ?: return
        context.dataStore.edit { p ->
            val map = LinkedHashMap(com.allenpeter.dailytracker.domain.LearnedCategories.decode(p[Keys.learned]))
            map.remove(key)
            map[key] = category
            p[Keys.learned] = com.allenpeter.dailytracker.domain.LearnedCategories.encode(map)
        }
    }

    suspend fun claimBudgetAlert(key: String): Boolean {
        var fresh = false
        context.dataStore.edit { p ->
            val seen = p[Keys.budgetAlertSent].orEmpty().split(',').filter { it.isNotBlank() }
            if (key !in seen) {
                fresh = true
                p[Keys.budgetAlertSent] = (seen.takeLast(60) + key).joinToString(",")
            }
        }
        return fresh
    }

    suspend fun recordBackupError(message: String) = context.dataStore.edit { it[Keys.backupError] = message }

    suspend fun finishOnboarding(currencyCode: String, budgetCents: Long) = context.dataStore.edit {
        it[Keys.currency] = currencyCode
        it[Keys.budget] = budgetCents.coerceAtLeast(0)
        it[Keys.onboarded] = true
    }

    suspend fun restore(settings: AppSettings) {
        context.dataStore.edit {
            it[Keys.currency] = settings.currencyCode
            it[Keys.theme] = settings.themeMode.name
            it[Keys.period] = settings.period.name
            it[Keys.accent] = settings.accent.name
            it[Keys.budget] = settings.budgetCents
            it[Keys.checkIn] = settings.dailyCheckIn
            it[Keys.checkInMinutes] = settings.checkInMinutes
            it[Keys.onboarded] = true
            it[Keys.categoryBudgets] = com.allenpeter.dailytracker.domain.CategoryBudgets.encode(settings.categoryBudgets)
            it[Keys.goals] = com.allenpeter.dailytracker.domain.Goals.encode(settings.goals)
            it[Keys.learned] = com.allenpeter.dailytracker.domain.LearnedCategories.encode(settings.learnedCategories)
            // App lock is deliberately not restored: it depends on this phone's screen lock.
        }
    }

    suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }

    companion object {
        /** Currency of the phone's region (AED in the UAE, INR in India …), USD as a fallback. */
        fun defaultCurrencyCode(): String =
            runCatching { Currency.getInstance(Locale.getDefault()).currencyCode }.getOrNull() ?: "USD"
    }
}

/** Notification side effects the repository triggers; implemented in reminders/ReminderScheduler.kt. */
interface ReminderSink {
    fun schedule(task: TaskEntity)
    fun cancel(taskId: Long)
}

/** Things that should happen after the user does something (streak, budget alerts, widget). */
interface ActivityHooks {
    suspend fun onTaskActivity() {}
    suspend fun onMoneyActivity(tx: TxEntity) {}
}

/** Single entry point the UI uses for tasks and Daybook entries. */
class TrackerRepository(
    private val db: AppDatabase,
    private val reminders: ReminderSink,
    private val hooks: ActivityHooks = object : ActivityHooks {},
) {

    private val tasks = db.taskDao()
    private val txs = db.txDao()

    // ---- Tasks ----
    fun allTasks(): Flow<List<TaskEntity>> = tasks.observeAll()
    fun tasksBetween(range: LongRange): Flow<List<TaskEntity>> = tasks.observeBetween(range.first, range.last)
    suspend fun getTask(id: Long): TaskEntity? = tasks.getById(id)

    suspend fun addTask(task: TaskEntity): Long {
        val id = tasks.insert(task.copy(id = 0, text = task.text.trim()))
        reminders.schedule(task.copy(id = id))
        runCatching { hooks.onTaskActivity() }
        return id
    }

    suspend fun addTask(text: String, epochDay: Long?): Long = addTask(TaskEntity(text = text, epochDay = epochDay))

    suspend fun updateTask(task: TaskEntity) {
        val clean = task.copy(text = task.text.trim())
        tasks.update(clean)
        reminders.schedule(clean)
    }

    suspend fun deleteTask(task: TaskEntity) {
        tasks.delete(task)
        reminders.cancel(task.id)
    }

    suspend fun restoreTasks(items: List<TaskEntity>) {
        tasks.insertAll(items)
        items.forEach(reminders::schedule)
    }

    /**
     * Ticks a task on or off. A repeating task doesn't stay done: it moves to its next date
     * (reminder included), and the returned date says where it went.
     */
    suspend fun toggleTask(task: TaskEntity, today: LocalDate = LocalDate.now()): LocalDate? {
        val repeat = com.allenpeter.dailytracker.domain.RepeatRule.parse(task.repeatRule)
        if (!task.done && repeat.repeats) {
            val start = task.epochDay?.let(LocalDate::ofEpochDay) ?: today
            val after = if (start.isAfter(today)) start else today
            val next = repeat.nextAfter(start, after) ?: return null
            // Keep a finished record for the day it was done, so Today still shows it ticked
            // ("1 of 6 done") and it lands in Done — then move the task itself to its next date.
            val doneDay = if (start.isAfter(today)) start else today
            val record = tasks.insert(
                task.copy(id = 0, epochDay = doneDay.toEpochDay(), done = true, remindAt = null, repeatRule = Repeat.NONE.name, doneAt = System.currentTimeMillis()),
            )
            lastRepeatRecord[task.id] = record
            updateTask(
                task.copy(
                    epochDay = next.toEpochDay(),
                    remindAt = task.remindAt?.let { ReminderTimes.shiftToDay(it, next) },
                ),
            )
            runCatching { hooks.onTaskActivity() }
            return next
        }
        // Remember when it was ticked off (cleared again if unticked).
        updateTask(task.copy(done = !task.done, doneAt = if (task.done) null else System.currentTimeMillis()))
        if (!task.done) runCatching { hooks.onTaskActivity() }
        return null
    }

    /** The finished record made by the last tick of each repeating task, for Undo. */
    private val lastRepeatRecord = java.util.concurrent.ConcurrentHashMap<Long, Long>()

    /** Undo for a ticked repeating task: back to its old date, and its "done" record removed. */
    suspend fun undoRepeatTick(original: TaskEntity) {
        updateTask(original)
        lastRepeatRecord.remove(original.id)?.let { id -> tasks.getById(id)?.let { tasks.delete(it) } }
    }

    suspend fun clearReminder(taskId: Long) {
        val t = tasks.getById(taskId) ?: return
        tasks.update(t.copy(remindAt = null))
    }

    /** Re-arms every future reminder (after a reboot, a restore, or a time-zone change). */
    suspend fun rescheduleAll(now: Long = System.currentTimeMillis()) {
        tasks.pendingReminders(now).forEach(reminders::schedule)
    }

    // ---- Daybook ----
    fun txBetween(range: LongRange): Flow<List<TxEntity>> = txs.observeBetween(range.first, range.last)
    fun balance(): Flow<Long> = txs.observeBalance()
    fun spent(range: LongRange): Flow<Long> = txs.observeSpent(range.first, range.last)

    suspend fun getTx(id: Long): TxEntity? = txs.getById(id)
    suspend fun lastCategory(type: String): String? = txs.lastCategory(type)
    suspend fun lastPayment(): String? = txs.lastPayment()
    fun byCurrency(range: LongRange): Flow<List<com.allenpeter.dailytracker.data.db.CurrencyTotals>> =
        txs.observeByCurrency(range.first, range.last)
    suspend fun otherCurrencies(): List<String> = txs.otherCurrencies()

    /**
     * One book: entries saved in another currency (version 2.3.0 kept them separately) are converted
     * to the main currency at [rate]; the original amount stays in the note ("INR 100.00 @ 0.0417").
     */
    suspend fun convertForeignEntries(rate: (String) -> java.math.BigDecimal?) {
        txs.foreignEntries().forEach { t ->
            val code = t.currency ?: return@forEach
            val r = rate(code) ?: return@forEach
            val original = "$code ${com.allenpeter.dailytracker.domain.Money.plain(t.amountCents)} @ ${com.allenpeter.dailytracker.domain.FxRates.rateText(r)}"
            txs.upsert(
                t.copy(
                    amountCents = com.allenpeter.dailytracker.domain.FxRates.convert(t.amountCents, r),
                    note = listOf(t.note.trim(), original).filter { it.isNotBlank() }.joinToString(" · "),
                    currency = null,
                ),
            )
        }
    }

    /** The last transfer half removed along with its partner, so Undo brings both back. */
    private var lastPartner: TxEntity? = null

    /** Deletes an entry. A transfer's other half (AED sent ↔ INR received) is deleted with it. */
    suspend fun deleteTx(tx: TxEntity) {
        val partner = transferPartner(tx)
        txs.delete(tx)
        if (partner != null) txs.delete(partner)
        lastPartner = partner
    }

    suspend fun restoreTx(tx: TxEntity) {
        val partner = lastPartner?.takeIf { p -> transferKey(p) != null && transferKey(p) == transferKey(tx) }
        txs.insertAll(listOfNotNull(tx, partner))
        lastPartner = null
    }

    private fun transferKey(tx: TxEntity): String? =
        tx.externalId?.takeIf { it.startsWith("xfer:") }?.substringBeforeLast(':')

    private suspend fun transferPartner(tx: TxEntity): TxEntity? {
        val key = transferKey(tx) ?: return null
        val other = if (tx.externalId!!.endsWith(":out")) "$key:in" else "$key:out"
        return txs.byExternal(other)
    }

    /**
     * Money moved between the user's own currencies — e.g. AED 1,000 sent from Dubai, ₹23,000
     * received in India. Saved as two linked entries in "Transfer" (never counted as spending or
     * income). A null currency means the main one.
     */
    suspend fun addTransfer(
        fromCurrency: String?, fromCents: Long, toCurrency: String?, toCents: Long,
        day: LocalDate, fromLabel: String, toLabel: String, note: String,
    ) {
        val key = "xfer:" + System.currentTimeMillis()
        val extra = note.trim().takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""
        txs.insert(
            TxEntity(
                type = TxType.EXPENSE.name, amountCents = fromCents, category = com.allenpeter.dailytracker.domain.Categories.TRANSFER,
                epochDay = day.toEpochDay(), note = "Sent → $toLabel$extra", payment = Payment.BANK.name,
                externalId = "$key:out", currency = fromCurrency,
            ),
        )
        txs.insert(
            TxEntity(
                type = TxType.INCOME.name, amountCents = toCents, category = com.allenpeter.dailytracker.domain.Categories.TRANSFER,
                epochDay = day.toEpochDay(), note = "Received ← $fromLabel$extra", payment = Payment.BANK.name,
                externalId = "$key:in", currency = toCurrency,
            ),
        )
    }

    /** Saves a new or edited entry and returns its id. */
    suspend fun saveTx(tx: TxEntity, today: LocalDate = LocalDate.now()): Long {
        val repeat = Repeat.fromName(tx.repeatRule)
        val start = LocalDate.ofEpochDay(tx.epochDay)
        val withNext = if (repeat == Repeat.NONE) {
            tx.copy(repeatNext = null)
        } else {
            // Keep the schedule if only the note/amount changed; otherwise start from the entry's date.
            val old = if (tx.id > 0) txs.getById(tx.id) else null
            val keep = old != null && old.repeatRule == tx.repeatRule && old.epochDay == tx.epochDay && old.repeatNext != null
            tx.copy(repeatNext = if (keep) old!!.repeatNext else repeat.nextAfter(start, start)?.toEpochDay())
        }
        val id = if (withNext.id == 0L) txs.insert(withNext) else withNext.id.also { txs.upsert(withNext) }
        materializeRepeats(today)
        runCatching { hooks.onMoneyActivity(withNext) }
        return id
    }

    /** True when this payment is already in the Daybook (from another app, a paste or a share). */
    suspend fun hasSimilar(tx: TxEntity, at: Long): Boolean {
        val ext = tx.externalId
        if (ext != null && txs.countExternal(ext) > 0) return true
        val shop = tx.note.substringBefore(" · ").trim()
        val window = 30 * 60_000L
        return txs.countSimilar(tx.type, tx.amountCents, tx.epochDay, shop, at - window, at + window) > 0
    }

    /**
     * One-time clean-up: the same bank payment added more than once (before duplicates were caught)
     * — same type, amount, day and note, from bank messages, within 20 minutes. The first one stays.
     * Returns how many were removed.
     */
    suspend fun removeDuplicateBankEntries(): Int {
        var removed = 0
        val kept = ArrayList<TxEntity>()
        txs.smsEntries().forEach { t ->
            val twin = kept.lastOrNull { k ->
                k.type == t.type && k.amountCents == t.amountCents && k.epochDay == t.epochDay &&
                    k.note.trim().equals(t.note.trim(), ignoreCase = true) && kotlin.math.abs(t.createdAt - k.createdAt) <= 20 * 60_000L
            }
            if (twin != null) {
                txs.delete(t)
                removed++
            } else {
                kept += t
            }
        }
        return removed
    }

    /** Adds an entry read from a bank SMS unless that SMS was already added. Returns the new id or null. */
    suspend fun addFromSms(tx: TxEntity): Long? {
        val ext = tx.externalId ?: return null
        if (txs.countExternal(ext) > 0) return null
        val id = txs.insert(tx.copy(id = 0))
        runCatching { hooks.onMoneyActivity(tx) }
        return id
    }

    suspend fun spentOnce(range: LongRange): Long = txs.spent(range.first, range.last)
    suspend fun txsBetween(range: LongRange): List<TxEntity> = txs.between(range.first, range.last)
    suspend fun spentIn(category: String, range: LongRange): Long = txs.spentIn(category, range.first, range.last)
    suspend fun earnedOnce(range: LongRange): Long = txs.earned(range.first, range.last)
    suspend fun earnedIn(category: String, range: LongRange): Long = txs.earnedIn(category, range.first, range.last)
    suspend fun balanceOnce(): Long = txs.balanceOnce()
    suspend fun tasksOn(day: LocalDate, includeOpenPast: Boolean): List<TaskEntity> = tasks.onDay(day.toEpochDay(), includeOpenPast)
    suspend fun tasksDoneBetween(range: LongRange): Int = tasks.doneBetween(range.first, range.last)
    suspend fun tasksDueBetween(range: LongRange): Int = tasks.countBetween(range.first, range.last)
    suspend fun spentByCategory(range: LongRange): List<com.allenpeter.dailytracker.data.db.CategoryTotal> =
        txs.spentByCategory(range.first, range.last)
    fun taskLists(): Flow<List<String>> = tasks.observeLists()

    /**
     * Adds the automatic copies of repeating entries (rent on the 1st, salary on the 28th …)
     * that have come due. Safe to call often: each copy is made exactly once.
     * Returns how many entries were added.
     */
    suspend fun materializeRepeats(today: LocalDate = LocalDate.now()): Int = db.withTransaction {
        var added = 0
        txs.dueRepeats(today.toEpochDay()).forEach { template ->
            val repeat = Repeat.fromName(template.repeatRule)
            val start = LocalDate.ofEpochDay(template.epochDay)
            var next: LocalDate? = template.repeatNext?.let(LocalDate::ofEpochDay)
            var guard = 0
            while (next != null && !next.isAfter(today) && guard < 400) {
                txs.insert(
                    template.copy(
                        id = 0,
                        epochDay = next.toEpochDay(),
                        createdAt = System.currentTimeMillis(),
                        repeatRule = Repeat.NONE.name,
                        repeatNext = null,
                    ),
                )
                added++
                guard++
                next = repeat.nextAfter(start, next)
            }
            txs.update(template.copy(repeatNext = next?.toEpochDay()))
        }
        added
    }

    // ---- Search ----
    fun searchTasks(q: String): Flow<List<TaskEntity>> = tasks.search(q)
    fun searchTx(q: String): Flow<List<TxEntity>> = txs.search(q)

    // ---- Widget ----
    suspend fun todaySnapshot(today: LocalDate = LocalDate.now()): TodaySnapshot {
        val d = today.toEpochDay()
        val list = tasks.todayList(d)
        return TodaySnapshot(
            tasksDone = list.count { it.done },
            tasksTotal = list.size,
            spentCents = txs.spent(d, d),
            openTasks = list.filter { !it.done },
        )
    }

    // ---- Bulk (backup, restore, erase) ----
    suspend fun allTasksOnce(): List<TaskEntity> = tasks.getAll()
    suspend fun allTxOnce(): List<TxEntity> = txs.getAll()

    suspend fun replaceAll(newTasks: List<TaskEntity>, newTx: List<TxEntity>) {
        tasks.withReminders().forEach { reminders.cancel(it.id) }
        db.withTransaction {
            tasks.deleteAll()
            txs.deleteAll()
            tasks.insertAll(newTasks)
            txs.insertAll(newTx)
        }
        rescheduleAll()
        materializeRepeats()
    }

    suspend fun eraseAll() {
        tasks.withReminders().forEach { reminders.cancel(it.id) }
        db.withTransaction {
            tasks.deleteAll()
            txs.deleteAll()
        }
    }
}

data class TodaySnapshot(
    val tasksDone: Int,
    val tasksTotal: Int,
    val spentCents: Long,
    /** Today's tasks still to do (overdue and undated included), important first. */
    val openTasks: List<TaskEntity> = emptyList(),
)
