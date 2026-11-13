package com.allenpeter.dailytracker.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.allenpeter.dailytracker.DailyTrackerApp
import com.allenpeter.dailytracker.domain.AutoBackupPlan
import com.allenpeter.dailytracker.domain.BackupFrequency
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * WhatsApp-style backup: the user picks ONE backup file once (Google Drive, phone storage,
 * OneDrive …). After that "Back up now" and the nightly automatic backup simply overwrite that
 * file with everything as it is right now. No Google sign-in or internet permission is needed —
 * the Drive app itself uploads the file.
 */
class AutoBackup(
    private val context: Context,
    private val backupManager: BackupManager,
    private val repository: TrackerRepository,
    private val settingsRepository: SettingsRepository,
) {
    private val lock = Mutex()

    /** Remembers the file the user just picked so we can keep writing to it later. */
    suspend fun useLocation(uri: Uri): Boolean {
        val resolver = context.contentResolver
        val kept = runCatching {
            resolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }.isSuccess
        if (!kept) return false
        // Let go of the previous file, if any, so we don't hold permissions we no longer use.
        settingsRepository.current().backupUri
            ?.takeIf { it != uri.toString() }
            ?.let { old ->
                runCatching {
                    resolver.releasePersistableUriPermission(
                        Uri.parse(old),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
            }
        settingsRepository.setBackupLocation(uri.toString())
        return true
    }

    /** Writes the backup to the chosen file now. Returns the number of items saved. */
    suspend fun backupNow(automatic: Boolean = false): Int = lock.withLock {
        val s = settingsRepository.current()
        val uri = s.backupUri?.let(Uri::parse) ?: throw BackupException("Choose where to keep your backup first.")
        if (automatic) {
            val itemsNow = repository.allTasksOnce().size + repository.allTxOnce().size
            if (AutoBackupPlan.shouldSkipEmpty(itemsNow, s.lastBackupItems)) {
                throw BackupException("Skipped: nothing on this phone yet, so your existing backup was kept.")
            }
        }
        val n = try {
            backupManager.backup(uri)
        } catch (e: BackupException) {
            throw e
        } catch (e: SecurityException) {
            throw BackupException("Daysum lost access to the backup file. Choose it again.")
        } catch (e: Exception) {
            throw BackupException("Couldn't write the backup: ${e.localizedMessage ?: e.javaClass.simpleName}")
        }
        settingsRepository.recordBackup(System.currentTimeMillis(), n)
        n
    }

    /** Runs the automatic backup if one is due. Used by the nightly worker. */
    suspend fun runIfDue(now: LocalDateTime = LocalDateTime.now()) {
        val s = settingsRepository.current()
        if (s.backupUri == null || !AutoBackupPlan.isDue(s.backupFrequency, s.lastBackupAt, now)) return
        try {
            backupNow(automatic = true)
        } catch (e: BackupException) {
            settingsRepository.recordBackupError(e.message ?: "Backup didn't finish")
        }
    }

    /**
     * Catch-up: when Daysum is opened (or comes back to the screen) and the backup that should
     * have run since the last 2 AM didn't — the phone was off, Android's battery saver held the
     * nightly job back, or the battery was low — it runs now, quietly in the background.
     */
    suspend fun catchUpIfMissed(now: LocalDateTime = LocalDateTime.now()) {
        val s = settingsRepository.current()
        if (s.backupUri == null || s.backupFrequency == BackupFrequency.OFF) return
        // Only after today's 2 AM slot has passed, so it doesn't run twice around midnight.
        if (now.toLocalTime().isBefore(AutoBackupPlan.RUN_AT)) return
        runIfDue(now)
    }

    /** Starts (or stops) the nightly check. [replace] = true when the user changed the setting. */
    fun schedule(frequency: BackupFrequency, hasLocation: Boolean, replace: Boolean) {
        val wm = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        // The first version of this job had a 3-hour "flex" window, which made it run around
        // 11 PM instead of 2 AM, and waited for "battery not low". Retire it for the new one.
        wm.cancelUniqueWork(OLD_WORK_NAME)
        if (frequency == BackupFrequency.OFF || !hasLocation) {
            wm.cancelUniqueWork(WORK_NAME)
            return
        }
        // Checks once a day around 2 AM; whether it actually backs up depends on daily/weekly/monthly.
        // No battery condition: the backup is one small file and takes a moment.
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(AutoBackupPlan.delayUntilNextRun(LocalDateTime.now()).toMinutes(), TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(
            WORK_NAME,
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
    }

    /** "Google Drive · Daysum-backup.json" for the Settings screen. */
    suspend fun describe(uriString: String?): String? = withContext(Dispatchers.IO) {
        val uri = uriString?.let(Uri::parse) ?: return@withContext null
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
        val place = when {
            uri.authority.orEmpty().startsWith("com.google.android.apps.docs") -> "Google Drive"
            uri.authority == "com.android.externalstorage.documents" -> "This phone"
            uri.authority == "com.android.providers.downloads.documents" -> "Downloads"
            uri.authority.orEmpty().contains("skydrive", ignoreCase = true) -> "OneDrive"
            uri.authority.orEmpty().contains("dropbox", ignoreCase = true) -> "Dropbox"
            else -> null
        }
        listOfNotNull(place, name).joinToString(" · ").ifBlank { "Selected file" }
    }

    companion object {
        const val WORK_NAME = "auto-backup-v2"
        private const val OLD_WORK_NAME = "auto-backup"
        const val FILE_NAME = "Daysum-backup.json"
    }
}

/** Woken by WorkManager about once a day; survives reboots and app updates. */
class AutoBackupWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as? DailyTrackerApp ?: return Result.success()
        app.container.autoBackup.runIfDue()
        return Result.success()
    }
}
