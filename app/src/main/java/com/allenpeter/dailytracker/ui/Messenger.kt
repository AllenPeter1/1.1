package com.allenpeter.dailytracker.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * App-wide snackbar ("Expense added — AED 25.00", "Task deleted · Undo"). It lives at the root,
 * so a message sent just before leaving a screen still shows on the next one.
 * Kept short: 2 seconds for a message, 4 seconds when it offers Undo.
 */
class Messenger(private val scope: CoroutineScope, val host: SnackbarHostState) {
    private var timer: Job? = null

    fun show(text: String, actionLabel: String? = null, onAction: () -> Unit = {}) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            timer?.cancel()
            timer = scope.launch {
                delay(if (actionLabel != null) UNDO_MS else MESSAGE_MS)
                host.currentSnackbarData?.dismiss()
            }
            val result = host.showSnackbar(
                message = text,
                actionLabel = actionLabel,
                duration = SnackbarDuration.Indefinite,
            )
            if (result == SnackbarResult.ActionPerformed) onAction()
        }
    }

    private companion object {
        const val MESSAGE_MS = 2_000L
        const val UNDO_MS = 4_000L
    }
}

val LocalMessenger = staticCompositionLocalOf<Messenger> { error("Messenger not provided") }

/** Something the app was opened for: a shortcut, widget button, notification or shared text. */
sealed interface ShortcutAction {
    data object ADD_ENTRY : ShortcutAction
    data object ADD_TASK : ShortcutAction
    /** Open the voice assistant straight away. */
    data object VOICE : ShortcutAction
    /** Open the Daybook (e.g. from a "Payment spotted" notification). */
    data object OPEN_DAYBOOK : ShortcutAction
    /** Open an existing entry (e.g. one added from an SMS) for editing. */
    data class OpenEntry(val id: Long) : ShortcutAction
    /** Text shared from another app (a bank SMS, a note …) to turn into a task or entry. */
    data class Shared(val text: String) : ShortcutAction
}
