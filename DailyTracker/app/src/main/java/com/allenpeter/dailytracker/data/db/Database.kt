package com.allenpeter.dailytracker.data.db

import android.content.Context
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
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "tasks", indices = [Index("epochDay")])
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    /** LocalDate.toEpochDay() of the due day; null = no date. */
    val epochDay: Long?,
    val done: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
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
)

@Dao
interface TaskDao {
    /** Open tasks first (by due date, undated last), then completed ones. */
    @Query(
        """
        SELECT * FROM tasks
        ORDER BY done, CASE WHEN epochDay IS NULL THEN 1 ELSE 0 END, epochDay, createdAt
        """
    )
    fun observeAll(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE epochDay BETWEEN :fromDay AND :toDay ORDER BY done, createdAt")
    fun observeBetween(fromDay: Long, toDay: Long): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks ORDER BY createdAt")
    suspend fun getAll(): List<TaskEntity>

    @Insert
    suspend fun insert(task: TaskEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<TaskEntity>)

    @Update
    suspend fun update(task: TaskEntity)

    @Delete
    suspend fun delete(task: TaskEntity)

    @Query("DELETE FROM tasks WHERE done = 1")
    suspend fun deleteCompleted(): Int

    @Query("SELECT * FROM tasks WHERE done = 1")
    suspend fun getCompleted(): List<TaskEntity>

    @Query("DELETE FROM tasks")
    suspend fun deleteAll()
}

@Dao
interface TxDao {
    @Query("SELECT * FROM transactions WHERE epochDay BETWEEN :fromDay AND :toDay ORDER BY epochDay DESC, createdAt DESC")
    fun observeBetween(fromDay: Long, toDay: Long): Flow<List<TxEntity>>

    /** All-time balance: income minus expenses. */
    @Query("SELECT COALESCE(SUM(CASE WHEN type = 'INCOME' THEN amountCents ELSE -amountCents END), 0) FROM transactions")
    fun observeBalance(): Flow<Long>

    @Query("SELECT * FROM transactions WHERE id = :id")
    suspend fun getById(id: Long): TxEntity?

    @Query("SELECT category FROM transactions WHERE type = :type ORDER BY createdAt DESC LIMIT 1")
    suspend fun lastCategory(type: String): String?

    @Query("SELECT * FROM transactions ORDER BY epochDay, createdAt")
    suspend fun getAll(): List<TxEntity>

    @Upsert
    suspend fun upsert(tx: TxEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<TxEntity>)

    @Delete
    suspend fun delete(tx: TxEntity)

    @Query("DELETE FROM transactions")
    suspend fun deleteAll()
}

@Database(entities = [TaskEntity::class, TxEntity::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun taskDao(): TaskDao
    abstract fun txDao(): TxDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "daily_tracker.db")
                // Future schema changes: add .addMigrations(...) here. Never use destructive migration,
                // it would wipe users' data.
                .build()
    }
}
