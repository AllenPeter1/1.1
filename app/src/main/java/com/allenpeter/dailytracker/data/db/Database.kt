package com.allenpeter.dailytracker.data.db

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "tasks", indices = [Index("epochDay")])
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    /** LocalDate.toEpochDay() of the due day; null = no date. */
    val epochDay: Long?,
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    /** Epoch millis of the reminder notification; null = no reminder. (Added in DB version 2.) */
    val remindAt: Long? = null,
    /** Repeat.name. A repeating task rolls forward to its next date when ticked off. */
    @ColumnInfo(defaultValue = "NONE") val repeatRule: String = "NONE",
    /** Starred tasks are listed first and get a flag. */
    @ColumnInfo(defaultValue = "0") val important: Boolean = false,
    /** Free-text notes. (Added in DB version 3; null = none.) */
    val notes: String? = null,
    /** Sub-tasks, encoded by domain/Checklist ("1|done item\n0|open item"). */
    val checklist: String? = null,
    /** List / tag name such as "Work" or "Home"; null = no list. */
    val listName: String? = null,
    /** When it was ticked off (epoch millis); null = not done, or done before DB version 5. */
    val doneAt: Long? = null,
)

@Entity(tableName = "transactions", indices = [Index("epochDay")])
data class TxEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** TxType.name — INCOME or EXPENSE. */
    val type: String,
    /** Hundredths of the currency unit, always 2 implied decimals. */
    val amountCents: Long,
    /** Category.name from domain/Daybook.kt. */
    val category: String,
    val epochDay: Long,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    /** Payment.name (Cash, Card …). UNSET for entries made before version 2. */
    @ColumnInfo(defaultValue = "UNSET") val payment: String = "UNSET",
    /** Repeat.name. A repeating entry (rent, salary) is copied automatically on each due day. */
    @ColumnInfo(defaultValue = "NONE") val repeatRule: String = "NONE",
    /** Epoch day the next automatic copy is due; null when not repeating. */
    val repeatNext: Long? = null,
    /** Where the entry came from: null = typed by hand, "SMS", "VOICE" or "QUICK". (DB version 3.) */
    val source: String? = null,
    /** Fingerprint of the bank SMS it was read from, so the same SMS is never added twice. */
    val externalId: String? = null,
    /**
     * ISO code when the entry is in another currency than the app's main one ("INR" for an Indian
     * account on an AED app); null = the main currency. (DB version 4.)
     */
    val currency: String? = null,
)

/** Counts in the main-currency totals: not another currency, and not a transfer between currencies. */
val TxEntity.inMainTotals: Boolean get() = currency == null && category !in com.allenpeter.dailytracker.domain.Categories.NOT_COUNTED

/** One currency's totals in a period: money in and out, and transfers sent and received. */
data class CurrencyTotals(
    /** "" = the main currency. */
    val currency: String,
    val income: Long,
    val expense: Long,
    val transferIn: Long,
    val transferOut: Long,
)

/** One row of "where the money went": a category and its total. */
data class CategoryTotal(val category: String, val total: Long)

@Dao
interface TaskDao {
    /** Open tasks first (important, then by due date, undated last), then completed ones. */
    @Query(
        """
        SELECT * FROM tasks
        ORDER BY done, important DESC, CASE WHEN epochDay IS NULL THEN 1 ELSE 0 END, epochDay, createdAt
        """
    )
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE epochDay BETWEEN :fromDay AND :toDay ORDER BY done, important DESC, createdAt")
    fun observeBetween(fromDay: Long, toDay: Long): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE text LIKE '%' || :q || '%' OR notes LIKE '%' || :q || '%' OR listName LIKE '%' || :q || '%' ORDER BY done, epochDay DESC LIMIT 100")
    fun search(q: String): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getById(id: Long): TaskEntity?

    @Query("SELECT * FROM tasks WHERE done = 0 AND remindAt IS NOT NULL AND remindAt > :afterMillis")
    suspend fun pendingReminders(afterMillis: Long): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE remindAt IS NOT NULL")
    suspend fun withReminders(): List<TaskEntity>

    /** Same list as Home's "Today" tab: due today (done or not), plus open overdue and undated tasks. */
    @Query(
        """
        SELECT * FROM tasks
        WHERE epochDay = :day OR (done = 0 AND (epochDay IS NULL OR epochDay < :day))
        ORDER BY done, important DESC, CASE WHEN epochDay IS NULL THEN 1 ELSE 0 END, epochDay, createdAt
        """
    )
    suspend fun todayList(day: Long): List<TaskEntity>

    @Query("SELECT * FROM tasks ORDER BY createdAt")
    suspend fun getAll(): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE epochDay = :day OR (:includeOpenPast AND done = 0 AND (epochDay IS NULL OR epochDay < :day)) ORDER BY done, important DESC, createdAt")
    suspend fun onDay(day: Long, includeOpenPast: Boolean): List<TaskEntity>

    @Query("SELECT COUNT(*) FROM tasks WHERE done = 1 AND epochDay BETWEEN :fromDay AND :toDay")
    suspend fun doneBetween(fromDay: Long, toDay: Long): Int

    @Query("SELECT COUNT(*) FROM tasks WHERE epochDay BETWEEN :fromDay AND :toDay")
    suspend fun countBetween(fromDay: Long, toDay: Long): Int

    @Query("SELECT DISTINCT listName FROM tasks WHERE listName IS NOT NULL AND listName != '' ORDER BY listName")
    fun observeLists(): Flow<List<String>>

    @Insert
    suspend fun insert(task: TaskEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<TaskEntity>)

    @Update
    suspend fun update(task: TaskEntity)

    @Delete
    suspend fun delete(task: TaskEntity)

    @Query("DELETE FROM tasks")
    suspend fun deleteAll()
}

@Dao
interface TxDao {
    @Query("SELECT * FROM transactions WHERE epochDay BETWEEN :fromDay AND :toDay ORDER BY epochDay DESC, createdAt DESC")
    fun observeBetween(fromDay: Long, toDay: Long): Flow<List<TxEntity>>

    /** The same list once, newest first (assistant: "last expense on Saturday"). */
    @Query("SELECT * FROM transactions WHERE epochDay BETWEEN :fromDay AND :toDay ORDER BY epochDay DESC, createdAt DESC")
    suspend fun between(fromDay: Long, toDay: Long): List<TxEntity>

    /** Total expenses in a day range (used for budget, insights and Home). */
    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM transactions WHERE type = 'EXPENSE' AND currency IS NULL AND category NOT IN ('Transfer', 'Card bill') AND epochDay BETWEEN :fromDay AND :toDay")
    fun observeSpent(fromDay: Long, toDay: Long): Flow<Long>

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM transactions WHERE type = 'EXPENSE' AND currency IS NULL AND category NOT IN ('Transfer', 'Card bill') AND epochDay BETWEEN :fromDay AND :toDay")
    suspend fun spent(fromDay: Long, toDay: Long): Long

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM transactions WHERE type = 'EXPENSE' AND category = :category AND currency IS NULL AND epochDay BETWEEN :fromDay AND :toDay")
    suspend fun spentIn(category: String, fromDay: Long, toDay: Long): Long

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM transactions WHERE type = 'INCOME' AND currency IS NULL AND category NOT IN ('Transfer', 'Card bill') AND epochDay BETWEEN :fromDay AND :toDay")
    suspend fun earned(fromDay: Long, toDay: Long): Long

    @Query("SELECT COALESCE(SUM(amountCents), 0) FROM transactions WHERE type = 'INCOME' AND category = :category AND currency IS NULL AND epochDay BETWEEN :fromDay AND :toDay")
    suspend fun earnedIn(category: String, fromDay: Long, toDay: Long): Long

    @Query("SELECT COALESCE(SUM(CASE WHEN type = 'INCOME' THEN amountCents ELSE -amountCents END), 0) FROM transactions WHERE currency IS NULL AND category != 'Card bill'")
    suspend fun balanceOnce(): Long

    @Query(
        """
        SELECT category, SUM(amountCents) AS total FROM transactions
        WHERE type = 'EXPENSE' AND currency IS NULL AND category NOT IN ('Transfer', 'Card bill') AND epochDay BETWEEN :fromDay AND :toDay
        GROUP BY category ORDER BY total DESC
        """
    )
    suspend fun spentByCategory(fromDay: Long, toDay: Long): List<CategoryTotal>

    /** Same payment already in the Daybook? Same type and amount on the same day, added around the same time. */
    @Query(
        """
        SELECT COUNT(*) FROM transactions
        WHERE type = :type AND amountCents = :amount AND epochDay = :day
          AND (:shop = '' OR note LIKE :shop || '%' OR note = '')
          AND createdAt BETWEEN :from AND :to
        """
    )
    suspend fun countSimilar(type: String, amount: Long, day: Long, shop: String, from: Long, to: Long): Int

    /** Entries read from bank messages, oldest first — for the one-time duplicate clean-up. */
    @Query("SELECT * FROM transactions WHERE source = 'SMS' ORDER BY createdAt")
    suspend fun smsEntries(): List<TxEntity>

    @Query("SELECT COUNT(*) FROM transactions WHERE externalId = :externalId")
    suspend fun countExternal(externalId: String): Int

    /** All-time balance in the main currency: income minus expenses (transfers out included). */
    @Query("SELECT COALESCE(SUM(CASE WHEN type = 'INCOME' THEN amountCents ELSE -amountCents END), 0) FROM transactions WHERE currency IS NULL AND category != 'Card bill'")
    fun observeBalance(): Flow<Long>

    /** Per currency in a day range: money in, money out, transfers received and sent. */
    @Query(
        """
        SELECT COALESCE(currency, '') AS currency,
            COALESCE(SUM(CASE WHEN type = 'INCOME' AND category NOT IN ('Transfer', 'Card bill') THEN amountCents ELSE 0 END), 0) AS income,
            COALESCE(SUM(CASE WHEN type = 'EXPENSE' AND category NOT IN ('Transfer', 'Card bill') THEN amountCents ELSE 0 END), 0) AS expense,
            COALESCE(SUM(CASE WHEN type = 'INCOME' AND category = 'Transfer' THEN amountCents ELSE 0 END), 0) AS transferIn,
            COALESCE(SUM(CASE WHEN type = 'EXPENSE' AND category = 'Transfer' THEN amountCents ELSE 0 END), 0) AS transferOut
        FROM transactions WHERE epochDay BETWEEN :fromDay AND :toDay
        GROUP BY COALESCE(currency, '')
        """
    )
    fun observeByCurrency(fromDay: Long, toDay: Long): Flow<List<CurrencyTotals>>

    /** The other entry of a transfer (same "xfer:…" id, other side). */
    @Query("SELECT * FROM transactions WHERE externalId = :externalId LIMIT 1")
    suspend fun byExternal(externalId: String): TxEntity?

    /** Entries still kept in another currency (from version 2.3.0), to fold into the main one. */
    @Query("SELECT * FROM transactions WHERE currency IS NOT NULL")
    suspend fun foreignEntries(): List<TxEntity>

    /** Currencies used on entries besides the main one. */
    @Query("SELECT DISTINCT currency FROM transactions WHERE currency IS NOT NULL")
    suspend fun otherCurrencies(): List<String>

    @Query(
        """
        SELECT * FROM transactions
        WHERE note LIKE '%' || :q || '%' OR category LIKE '%' || :q || '%'
        ORDER BY epochDay DESC, createdAt DESC LIMIT 100
        """
    )
    fun search(q: String): Flow<List<TxEntity>>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: Long): TxEntity?

    @Query("SELECT category FROM transactions WHERE type = :type ORDER BY createdAt DESC LIMIT 1")
    suspend fun lastCategory(type: String): String?

    @Query("SELECT payment FROM transactions WHERE payment != 'UNSET' ORDER BY createdAt DESC LIMIT 1")
    suspend fun lastPayment(): String?

    /** Repeating entries whose next copy is due on or before [day]. */
    @Query("SELECT * FROM transactions WHERE repeatRule != 'NONE' AND repeatNext IS NOT NULL AND repeatNext <= :day")
    suspend fun dueRepeats(day: Long): List<TxEntity>

    @Query("SELECT * FROM transactions ORDER BY epochDay, createdAt")
    suspend fun getAll(): List<TxEntity>

    @Insert
    suspend fun insert(tx: TxEntity): Long

    @Upsert
    suspend fun upsert(tx: TxEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<TxEntity>)

    @Update
    suspend fun update(tx: TxEntity)

    @Delete
    suspend fun delete(tx: TxEntity)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}

/** Version 1 → 2: reminders, repeat rules and "important" on tasks; payment method and repeats on entries. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN remindAt INTEGER")
        db.execSQL("ALTER TABLE tasks ADD COLUMN repeatRule TEXT NOT NULL DEFAULT 'NONE'")
        db.execSQL("ALTER TABLE tasks ADD COLUMN important INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE transactions ADD COLUMN payment TEXT NOT NULL DEFAULT 'UNSET'")
        db.execSQL("ALTER TABLE transactions ADD COLUMN repeatRule TEXT NOT NULL DEFAULT 'NONE'")
        db.execSQL("ALTER TABLE transactions ADD COLUMN repeatNext INTEGER")
    }
}

/** Version 3 → 4: entries in other currencies (an INR account next to AED), for transfers and travel. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE transactions ADD COLUMN currency TEXT")
    }
}

/** Version 2 → 3: task notes, checklist and list; where an entry came from (SMS, voice …). */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN notes TEXT")
        db.execSQL("ALTER TABLE tasks ADD COLUMN checklist TEXT")
        db.execSQL("ALTER TABLE tasks ADD COLUMN listName TEXT")
        db.execSQL("ALTER TABLE transactions ADD COLUMN source TEXT")
        db.execSQL("ALTER TABLE transactions ADD COLUMN externalId TEXT")
    }
}

/** Version 4 → 5: when a task was ticked off, for "Done 2:41 pm · took 3 days". */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE tasks ADD COLUMN doneAt INTEGER")
    }
}

@Database(entities = [TaskEntity::class, TxEntity::class], version = 5, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun txDao(): TxDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "daily_tracker.db")
                // Never use destructive migration: it would wipe people's data. Add a Migration for each new version.
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build()
    }
}
