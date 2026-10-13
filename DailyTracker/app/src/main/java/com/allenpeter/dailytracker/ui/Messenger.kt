package com.allenpeter.dailytracker.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * App-wide snackbar ("Expense added — AED 25.00", "Task deleted · Undo"). It lives at the root,
 * so a message sent just before leaving a screen still shows on the next one.
 */
class Messenger(private val scope: CoroutineScope, val host: SnackbarHostState) {
    fun show(text: String, actionLabel: String? = null, onAction: () -> Unit = {}) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            val result = host.showSnackbar(
                message = text,
                actionLabel = actionLabel,
                duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) onAction()
        }
    }
}

val LocalMessenger = staticCompositionLocalOf<Messenger> { error("Messenger not provided") }

enum class ShortcutAction { ADD_ENTRY, ADD_TASK }
