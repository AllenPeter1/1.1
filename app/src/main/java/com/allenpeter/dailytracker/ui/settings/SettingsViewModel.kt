package com.allenpeter.dailytracker.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allenpeter.dailytracker.AppContainer
import com.allenpeter.dailytracker.data.Accent
import com.allenpeter.dailytracker.data.AppSettings
import com.allenpeter.dailytracker.data.BackupException
import com.allenpeter.dailytracker.data.ThemeMode
import com.allenpeter.dailytracker.domain.BackupFrequency
import java.time.LocalTime
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val c: AppContainer) : ViewModel() {

    private val settingsRepository = c.settingsRepository

    val settings: StateFlow<AppSettings?> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** "Google Drive · DailyTracker-backup.json", or null when no backup file is chosen yet. */
    val backupPlace: StateFlow<String?> = settingsRepository.settings
        .map { it.backupUri }
        .distinctUntilChanged()
        .map { c.autoBackup.describe(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun canUseExactTiming(): Boolean = c.reminderScheduler.canUseExactTiming()
    fun isBatteryUnrestricted(): Boolean = c.reminderScheduler.isBatteryUnrestricted()

    fun sendTestReminder() {
        c.reminderScheduler.scheduleTest()
        viewModelScope.launch {
            _messages.send("A test reminder will pop up in about 1 minute. Try locking your phone.")
        }
    }

    fun setCurrency(code: String) = act { settingsRepository.setCurrency(code) }
    fun setTheme(mode: ThemeMode) = act { settingsRepository.setThemeMode(mode) }
    fun setAccent(accent: Accent) = act { settingsRepository.setAccent(accent) }
    fun setBudget(cents: Long) = act { settingsRepository.setBudget(cents) }
    fun setAppLock(on: Boolean) = act { settingsRepository.setAppLock(on) }
    fun setHaptics(on: Boolean) = act { settingsRepository.setHaptics(on) }
    fun setSpeakReplies(on: Boolean) = act { settingsRepository.setSpeakReplies(on) }
    fun setBudgetAlerts(on: Boolean) = act { settingsRepository.setBudgetAlerts(on) }
    fun setWeeklySummary(on: Boolean) = act {
        settingsRepository.setWeeklySummary(on)
        c.reminderScheduler.scheduleWeekly(settingsRepository.current())
    }

    private val _voices = MutableStateFlow<List<com.allenpeter.dailytracker.data.Speaker.VoiceOption>>(emptyList())
    val voices: StateFlow<List<com.allenpeter.dailytracker.data.Speaker.VoiceOption>> = _voices.asStateFlow()

    fun loadVoices() = c.speaker.allVoices { _voices.value = it }
    fun defaultVoiceId(): String? = if (c.speaker.builtIn.isAvailable()) com.allenpeter.dailytracker.data.BuiltInVoice.DEFAULT_ID else null
    fun hasGoogleVoices(): Boolean = c.speaker.hasGoogleEngine()
    fun mediaMuted(): Boolean = runCatching {
        val am = c.context.getSystemService(android.media.AudioManager::class.java)
        am != null && am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 0
    }.getOrDefault(false)

    /** A short note if the built-in voice reported a problem (shown under "Test the voice"). */
    fun voiceProblem(): String? = com.allenpeter.dailytracker.data.VoiceGuard.lastError(c.context)
        ?.let { "Last problem: $it — your phone's voice was used instead." }

    fun builtInVoiceFailed(): Boolean = c.speaker.builtIn.isAvailable() && !c.speaker.builtInReady()
    fun retryBuiltInVoice() = com.allenpeter.dailytracker.data.VoiceGuard.reset(c.context)
    fun setVoice(name: String?, rate: Float) = act { settingsRepository.setVoice(name, rate) }
    fun stopVoice() = c.speaker.stop()

    /** Plays a short sample with this voice and speed. */
    fun previewVoice(name: String?, rate: Float) {
        val currency = settings.value?.currencyCode ?: "AED"
        c.speaker.speak(
            "Hi, I'm Daysum. You spent ${com.allenpeter.dailytracker.domain.Spoken.money(3250, currency)} on food today, and you have 3 tasks left.",
            name,
            rate,
        )
    }

    fun canReadSms(): Boolean = c.smsCapture.canRead()
    fun canReceiveSms(): Boolean = c.smsCapture.canReceive()

    fun setSmsAuto(on: Boolean) = act {
        settingsRepository.setSmsAuto(on)
        _messages.send(if (on) "Bank SMS will be added automatically" else "Automatic SMS entries are off")
    }

    fun importSms() = runFileTask {
        val n = c.smsCapture.importRecent(30)
        when (n) {
            0 -> "No new bank SMS found in the last 30 days"
            1 -> "Added 1 entry from your bank SMS"
            else -> "Added $n entries from your bank SMS"
        }
    }

    fun setCheckIn(on: Boolean) = act {
        settingsRepository.setDailyCheckIn(on)
        c.reminderScheduler.scheduleCheckIn(settingsRepository.current())
    }

    fun setCheckInTime(time: LocalTime) = act {
        settingsRepository.setCheckInMinutes(time.hour * 60 + time.minute)
        settingsRepository.setDailyCheckIn(true)
        c.reminderScheduler.scheduleCheckIn(settingsRepository.current())
    }

    /** Called when the user comes back from the system "Alarms & reminders" page. */
    fun rearm() = act { c.rearmEverything() }

    /** Export to Excel (CSV): tasks, money or both, date by date. */
    fun exportExcel(uri: Uri, tasks: Boolean, money: Boolean) = runFileTask {
        val rows = c.backupManager.exportExcel(uri, tasks = tasks, money = money)
        val what = when {
            tasks && money -> if (rows == 1) "row" else "rows"
            tasks -> if (rows == 1) "task" else "tasks"
            else -> if (rows == 1) "entry" else "entries"
        }
        "Exported $rows $what, date by date — open it in Excel or Google Sheets"
    }

    fun backup(uri: Uri) = runFileTask {
        val n = c.backupManager.backup(uri)
        "Backup saved ($n ${if (n == 1) "item" else "items"})"
    }

    /** The user picked (or created) the file to keep backing up to. Backs up straight away. */
    fun chooseBackupFile(uri: Uri) = runFileTask {
        if (!c.autoBackup.useLocation(uri)) {
            return@runFileTask "That location can't be used for automatic backups. Try Google Drive or your phone's storage."
        }
        var s = settingsRepository.current()
        if (s.backupFrequency == BackupFrequency.OFF) {
            settingsRepository.setBackupFrequency(BackupFrequency.DAILY)
            s = settingsRepository.current()
        }
        c.autoBackup.schedule(s.backupFrequency, hasLocation = true, replace = true)
        val n = c.autoBackup.backupNow()
        "Backed up ${items(n)} · it'll stay up to date ${s.backupFrequency.detail.lowercase()}"
    }

    fun backupNow() = runFileTask {
        val n = c.autoBackup.backupNow()
        "Backed up ${items(n)}"
    }

    fun setBackupFrequency(f: BackupFrequency) = act {
        settingsRepository.setBackupFrequency(f)
        val s = settingsRepository.current()
        c.autoBackup.schedule(f, s.backupUri != null, replace = true)
        _messages.send(if (f == BackupFrequency.OFF) "Automatic backup is off" else "Automatic backup: ${f.label.lowercase()}")
    }

    /** Set when a backup needs its password; the screen asks for it. */
    data class PasswordPrompt(val uri: Uri, val wrong: Boolean)
    private val _passwordPrompt = MutableStateFlow<PasswordPrompt?>(null)
    val passwordPrompt: StateFlow<PasswordPrompt?> = _passwordPrompt.asStateFlow()
    fun dismissPasswordPrompt() {
        _passwordPrompt.value = null
    }

    fun setBackupPassword(password: String?) = act {
        settingsRepository.setBackupPassword(password)
        _messages.send(if (password.isNullOrBlank()) "Backups are no longer password-protected" else "Backups are now protected with your password")
        // Re-save the backup straight away so the copy in Drive is protected too.
        if (settingsRepository.current().backupUri != null) runCatching { c.autoBackup.backupNow() }
    }

    fun restore(uri: Uri, password: String? = null) = runFileTask {
        _passwordPrompt.value = null
        // On this phone, try the saved backup password first.
        val pw = password ?: settingsRepository.current().backupPassword
        val n = try {
            c.backupManager.restore(uri, pw)
        } catch (e: com.allenpeter.dailytracker.data.BackupPasswordNeeded) {
            _passwordPrompt.value = PasswordPrompt(uri, wrong = password != null)
            return@runFileTask ""
        }
        // Restored with a password: keep protecting new backups with it.
        if (!pw.isNullOrBlank()) settingsRepository.setBackupPassword(pw)
        c.rearmEverything()
        // Like WhatsApp: after restoring from a file, keep backing up to that same file.
        if (settingsRepository.current().backupUri == null && c.autoBackup.useLocation(uri)) {
            settingsRepository.setBackupFrequency(BackupFrequency.DAILY)
            c.autoBackup.schedule(BackupFrequency.DAILY, hasLocation = true, replace = true)
            settingsRepository.recordBackup(System.currentTimeMillis(), n)
        }
        "Restored ${items(n)}"
    }

    /** Restore from the backup file that's already set up. */
    fun restoreFromBackupFile() {
        val uri = settings.value?.backupUri?.let(Uri::parse) ?: return
        restore(uri)
    }

    private fun items(n: Int) = "$n ${if (n == 1) "item" else "items"}"

    fun eraseAll() = runFileTask {
        c.repository.eraseAll()
        settingsRepository.clear()
        c.autoBackup.schedule(BackupFrequency.OFF, hasLocation = false, replace = true)
        c.reminderScheduler.scheduleCheckIn(settingsRepository.current())
        "All data erased"
    }

    private fun act(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private fun runFileTask(task: suspend () -> String) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val message = try {
                task()
            } catch (e: BackupException) {
                e.message ?: "Something went wrong"
            } catch (e: Exception) {
                "Something went wrong: ${e.localizedMessage ?: e.javaClass.simpleName}"
            } finally {
                _busy.value = false
            }
            if (message.isNotEmpty()) _messages.send(message)
        }
    }
}
