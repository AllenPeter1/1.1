package com.allenpeter.dailytracker.ui.assistant

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.allenpeter.dailytracker.AppContainer
import com.allenpeter.dailytracker.data.AssistantReply
import com.allenpeter.dailytracker.data.db.TaskEntity
import com.allenpeter.dailytracker.ui.components.PrimaryButton
import com.allenpeter.dailytracker.ui.theme.Tracker
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** How any screen talks to the assistant: listen by voice, or hand it a typed line. */
class AssistantController(
    val listen: () -> Unit,
    /** [defaultDay] is used for tasks typed without a date (Today tab → today, Upcoming → tomorrow). */
    val submit: (text: String, defaultDay: LocalDate?) -> Unit,
)

val LocalAssistant = staticCompositionLocalOf { AssistantController(listen = {}, submit = { _, _ -> }) }

class AssistantViewModel(private val c: AppContainer) : ViewModel() {

    private val _reply = MutableStateFlow<AssistantReply?>(null)
    /** The reply shown in the assistant sheet; null = sheet closed. */
    val reply: StateFlow<AssistantReply?> = _reply.asStateFlow()

    val speakReplies: StateFlow<Boolean> = c.settingsRepository.settings.map { it.speakReplies }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val lists: StateFlow<List<String>> = c.repository.taskLists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Runs one line through the assistant. Answers (and anything from voice when [showSheet])
     * open the sheet; [onDone] gets the result either way (for the snackbar, haptics and speech).
     */
    fun handle(text: String, source: String, defaultDay: LocalDate?, showSheet: Boolean, onDone: (AssistantReply) -> Unit) {
        if (text.isBlank()) return
        viewModelScope.launch {
            val r = try {
                c.assistant.handle(text, source, defaultDay)
            } catch (e: Exception) {
                AssistantReply(text, "Something went wrong: ${e.localizedMessage ?: e.javaClass.simpleName}", AssistantReply.Kind.NOT_UNDERSTOOD)
            }
            if (showSheet || r.kind == AssistantReply.Kind.ANSWER || r.kind == AssistantReply.Kind.NOT_UNDERSTOOD) _reply.value = r
            onDone(r)
        }
    }

    fun undo(r: AssistantReply) {
        val action = r.undo ?: return
        viewModelScope.launch { action() }
        if (_reply.value === r) _reply.value = null
    }

    fun dismiss() {
        _reply.value = null
    }

    fun loadTask(id: Long, onLoaded: (TaskEntity) -> Unit) {
        viewModelScope.launch { c.repository.getTask(id)?.let(onLoaded) }
    }

    fun saveTask(task: TaskEntity) {
        viewModelScope.launch { if (task.id > 0) c.repository.updateTask(task) else c.repository.addTask(task) }
    }
}

/** Opens the phone's speech-to-text screen; [onText] gets what was said. */
@Composable
fun rememberSpeechInput(onText: (String) -> Unit, onProblem: (String) -> Unit): () -> Unit {
    val latestText by rememberUpdatedState(onText)
    val latestProblem by rememberUpdatedState(onProblem)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !text.isNullOrBlank()) latestText(text)
    }
    return remember(launcher) {
        {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a task, an expense, or ask a question")
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            try {
                launcher.launch(intent)
            } catch (e: ActivityNotFoundException) {
                latestProblem("Voice input isn't available on this phone. Turn on Google voice typing and try again.")
            }
        }
    }
}

/** Reads text aloud with the phone's text-to-speech engine. */
@Composable
fun rememberSpeaker(): (String) -> Unit {
    val context = LocalContext.current
    val holder = remember { arrayOfNulls<TextToSpeech>(1) }
    val ready = remember { booleanArrayOf(false) }
    DisposableEffect(Unit) {
        val tts = TextToSpeech(context.applicationContext) { status -> ready[0] = status == TextToSpeech.SUCCESS }
        holder[0] = tts
        onDispose {
            ready[0] = false
            holder[0] = null
            runCatching {
                tts.stop()
                tts.shutdown()
            }
        }
    }
    return remember {
        { text: String ->
            if (ready[0]) {
                runCatching { holder[0]?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "daysum-reply") }
            }
        }
    }
}

private val EXAMPLES = listOf(
    "coffee 15",
    "lunch 32 by card",
    "salary 12000",
    "call mom tomorrow 6pm",
    "gym every weekday 7am",
    "how much did I spend this week?",
    "what are my tasks today?",
)

/** The assistant's reply: what you said, what it did, and Undo / Edit / Ask again. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AssistantSheet(
    reply: AssistantReply,
    onDismiss: () -> Unit,
    onUndo: (() -> Unit)?,
    onEdit: (() -> Unit)?,
    onAskAgain: () -> Unit,
    onTry: (String) -> Unit,
) {
    val c = Tracker.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = c.card) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.size(10.dp))
                Text("Daysum assistant", style = MaterialTheme.typography.titleMedium)
            }

            // What you said
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Text(
                    reply.heard,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .widthIn(max = 300.dp)
                        .clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            // What Daysum did / answered
            val (icon, tint) = kindStyle(reply.kind)
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.size(10.dp))
                Text(
                    reply.reply,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp))
                        .background(c.card2)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            if (reply.kind == AssistantReply.Kind.NOT_UNDERSTOOD || reply.kind == AssistantReply.Kind.ANSWER) {
                Text("Try saying", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EXAMPLES.forEach { ex -> SuggestionChip(onClick = { onTry(ex) }, label = { Text(ex) }) }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (onUndo != null) {
                    OutlinedButton(onClick = onUndo, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Undo")
                    }
                }
                if (onEdit != null) {
                    OutlinedButton(onClick = onEdit, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Edit")
                    }
                }
                PrimaryButton(text = "Ask again", onClick = onAskAgain, icon = Icons.Rounded.Mic, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun kindStyle(kind: AssistantReply.Kind): Pair<ImageVector, Color> = when (kind) {
    AssistantReply.Kind.TASK -> Icons.Rounded.TaskAlt to MaterialTheme.colorScheme.primary
    AssistantReply.Kind.EXPENSE -> Icons.AutoMirrored.Rounded.TrendingDown to Tracker.colors.expense
    AssistantReply.Kind.INCOME -> Icons.AutoMirrored.Rounded.TrendingUp to Tracker.colors.income
    AssistantReply.Kind.ANSWER -> Icons.Rounded.AutoAwesome to MaterialTheme.colorScheme.primary
    AssistantReply.Kind.NOT_UNDERSTOOD -> Icons.Rounded.QuestionMark to Tracker.colors.warning
}
