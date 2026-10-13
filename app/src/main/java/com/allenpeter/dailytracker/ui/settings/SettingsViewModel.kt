package com.allenpeter.dailytracker.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allenpeter.dailytracker.AppContainer
import com.allenpeter.dailytracker.data.Accent
import com.allenpeter.dailytracker.data.AppSettings
import com.allenpeter.dailytracker.data.BackupException
import com.allenpeter.dailytracker.data.ThemeMode
import java.time.LocalTime
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val c: AppContainer) : ViewModel() {

    private val settingsRepository = c.settingsRepository

    val settings: StateFlow<AppSettings?> = settingsRepository.settings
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

    fun exportCsv(uri: Uri) = runFileTask {
        val rows = c.backupManager.exportCsv(uri)
        "Exported $rows ${if (rows == 1) "entry" else "entries"} — open it in Excel or Google Sheets"
    }

    fun backup(uri: Uri) = runFileTask {
        val n = c.backupManager.backup(uri)
        "Backup saved ($n ${if (n == 1) "item" else "items"})"
    }

    fun restore(uri: Uri) = runFileTask {
        val n = c.backupManager.restore(uri)
        c.rearmEverything()
        "Restored $n ${if (n == 1) "item" else "items"}"
    }

    fun eraseAll() = runFileTask {
        c.repository.eraseAll()
        settingsRepository.clear()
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
            _messages.send(message)
        }
    }
}
