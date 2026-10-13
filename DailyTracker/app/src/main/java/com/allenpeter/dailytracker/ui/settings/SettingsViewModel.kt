package com.allenpeter.dailytracker.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allenpeter.dailytracker.data.AppSettings
import com.allenpeter.dailytracker.data.BackupException
import com.allenpeter.dailytracker.data.BackupManager
import com.allenpeter.dailytracker.data.SettingsRepository
import com.allenpeter.dailytracker.data.ThemeMode
import com.allenpeter.dailytracker.data.TrackerRepository
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val repository: TrackerRepository,
    private val backupManager: BackupManager,
) : ViewModel() {

    val settings: StateFlow<AppSettings?> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages = _messages.receiveAsFlow()

    fun setCurrency(code: String) {
        viewModelScope.launch { settingsRepository.setCurrency(code) }
    }

    fun setTheme(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun exportCsv(uri: Uri) = runFileTask {
        val rows = backupManager.exportCsv(uri)
        "Exported $rows ${if (rows == 1) "entry" else "entries"} to CSV"
    }

    fun backup(uri: Uri) = runFileTask {
        val n = backupManager.backup(uri)
        "Backup saved ($n ${if (n == 1) "item" else "items"})"
    }

    fun restore(uri: Uri) = runFileTask {
        val n = backupManager.restore(uri)
        "Restored $n ${if (n == 1) "item" else "items"}"
    }

    fun eraseAll() = runFileTask {
        repository.eraseAll()
        settingsRepository.clear()
        "All data erased"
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
