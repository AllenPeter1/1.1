package com.allenpeter.dailytracker.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import com.allenpeter.dailytracker.data.db.AppDatabase
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.data.db.TxEntity
import com.allenpeter.dailytracker.domain.Period
import java.io.IOException
import java.util.Currency
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

enum class ThemeMode(val label: String) { SYSTEM("System default"), LIGHT("Light"), DARK("Dark") }

data class AppSettings(
    val currencyCode: String,
    val themeMode: ThemeMode,
    val period: Period,
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val currency = stringPreferencesKey("currency_code")
        val theme = stringPreferencesKey("theme_mode")
        val period = stringPreferencesKey("daybook_period")
    }

    val settings: Flow<AppSettings> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            AppSettings(
                currencyCode = p[Keys.currency] ?: defaultCurrencyCode(),
                themeMode = p[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
                period = Period.fromName(p[Keys.period]),
            )
        }

    suspend fun setCurrency(code: String) {
        context.dataStore.edit { it[Keys.currency] = code }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.theme] = mode.name }
    }

    suspend fun setPeriod(period: Period) {
        context.dataStore.edit { it[Keys.period] = period.name }
    }

    suspend fun restore(settings: AppSettings) {
        context.dataStore.edit {
            it[Keys.currency] = settings.currencyCode
            it[Keys.theme] = settings.themeMode.name
            it[Keys.period] = settings.period.name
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

/** Single entry point the UI uses for tasks and Daybook entries. */
class TrackerRepository(private val db: AppDatabase) {

    private val tasks = db.taskDao()
    private val txs = db.txDao()

    // ---- Tasks ----
    fun allTasks(): Flow<List<TaskEntity>> = tasks.observeAll()
    fun tasksBetween(range: LongRange): Flow<List<TaskEntity>> = tasks.observeBetween(range.first, range.last)

    suspend fun addTask(text: String, epochDay: Long?): Long =
        tasks.insert(TaskEntity(text = text.trim(), epochDay = epochDay))

    suspend fun updateTask(task: TaskEntity) = tasks.update(task.copy(text = task.text.trim()))
    suspend fun deleteTask(task: TaskEntity) = tasks.delete(task)
    suspend fun restoreTasks(items: List<TaskEntity>) = tasks.insertAll(items)

    /** Removes completed tasks and returns them, so the caller can offer "Undo". */
    suspend fun clearCompleted(): List<TaskEntity> = db.withTransaction {
        val done = tasks.getCompleted()
        tasks.deleteCompleted()
        done
    }

    // ---- Daybook ----
    fun txBetween(range: LongRange): Flow<List<TxEntity>> = txs.observeBetween(range.first, range.last)
    fun balance(): Flow<Long> = txs.observeBalance()

    suspend fun getTx(id: Long): TxEntity? = txs.getById(id)
    suspend fun lastCategory(type: String): String? = txs.lastCategory(type)
    suspend fun saveTx(tx: TxEntity) = txs.upsert(tx)
    suspend fun deleteTx(tx: TxEntity) = txs.delete(tx)
    suspend fun restoreTx(tx: TxEntity) = txs.insertAll(listOf(tx))

    // ---- Bulk (backup, restore, erase) ----
    suspend fun allTasksOnce(): List<TaskEntity> = tasks.getAll()
    suspend fun allTxOnce(): List<TxEntity> = txs.getAll()

    suspend fun replaceAll(newTasks: List<TaskEntity>, newTx: List<TxEntity>) = db.withTransaction {
        tasks.deleteAll()
        txs.deleteAll()
        tasks.insertAll(newTasks)
        txs.insertAll(newTx)
    }

    suspend fun eraseAll() = db.withTransaction {
        tasks.deleteAll()
        txs.deleteAll()
    }
}
