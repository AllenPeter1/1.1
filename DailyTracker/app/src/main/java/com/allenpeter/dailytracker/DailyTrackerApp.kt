package com.allenpeter.dailytracker

import android.app.Application
import android.content.Context
import com.allenpeter.dailytracker.data.BackupManager
import com.allenpeter.dailytracker.data.SettingsRepository
import com.allenpeter.dailytracker.data.TrackerRepository
import com.allenpeter.dailytracker.data.db.AppDatabase

/** Simple manual dependency container — enough for an app this size. */
class AppContainer(context: Context) {
    private val database: AppDatabase by lazy { AppDatabase.build(context) }
    val repository: TrackerRepository by lazy { TrackerRepository(database) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(context) }
    val backupManager: BackupManager by lazy {
        BackupManager(context.contentResolver, repository, settingsRepository)
    }
}

class DailyTrackerApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
