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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.allenpeter.dailytracker.domain.AskPeriod
import com.allenpeter.dailytracker.domain.Question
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
    /** Opens the assistant chat (the "Ask AI" button). */
    val open: () -> Unit = {},
)

val LocalAssistant = staticCompositionLocalOf { AssistantController(listen = {}, submit = { _, _ -> }) }

class AssistantViewModel(private val c: AppContainer) : ViewModel() {

    private val _chat = MutableStateFlow<List<AssistantReply>>(emptyList())
    /** The conversation shown in the assistant sheet; empty = sheet closed. */
    val chat: StateFlow<List<AssistantReply>> = _chat.asStateFlow()

    /** "Talk back": Yes = replies are spoken, No = shown only. */
    val speakReplies: StateFlow<Boolean> = c.settingsRepository.settings.map { it.speakReplies }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setSpeakReplies(on: Boolean) {
        if (!on) c.speaker.stop()
        viewModelScope.launch { c.settingsRepository.setSpeakReplies(on) }
    }

    /** True when the phone's media volume is at zero (the voice would be silent). */
    fun mediaMuted(): Boolean = runCatching {
        val am = c.context.getSystemService(android.media.AudioManager::class.java)
        am != null && am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 0
    }.getOrDefault(false)

    private val _thinking = MutableStateFlow(false)
    val thinking: StateFlow<Boolean> = _thinking.asStateFlow()

    val lists: StateFlow<List<String>> = c.repository.taskLists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Runs one line through the assistant. While the chat is open, the last question is passed
     * along so follow-ups ("what about last week?") keep the topic. Answers open the chat;
     * [onDone] gets the result either way (snackbar, haptics, speech).
     */
    fun handle(text: String, source: String, defaultDay: LocalDate?, showSheet: Boolean, onDone: (AssistantReply) -> Unit) {
        if (text.isBlank()) return
        val open = _chat.value.isNotEmpty()
        val context = if (open) _chat.value.lastOrNull { it.question != null }?.question else null
        _thinking.value = true
        viewModelScope.launch {
            val r = try {
                c.assistant.handle(text, source, defaultDay, context = context)
            } catch (e: Exception) {
                AssistantReply(text, "Something went wrong: ${e.localizedMessage ?: e.javaClass.simpleName}", AssistantReply.Kind.NOT_UNDERSTOOD)
            }
            _thinking.value = false
            if (showSheet || open || r.kind == AssistantReply.Kind.ANSWER || r.kind == AssistantReply.Kind.NOT_UNDERSTOOD) {
                _chat.value = (_chat.value + r).takeLast(MAX_TURNS)
            }
            onDone(r)
        }
    }

    fun undo(r: AssistantReply) {
        val action = r.undo ?: return
        viewModelScope.launch { action() }
        _chat.value = _chat.value.map {
            if (it === r) it.copy(reply = r.reply + " — undone", spoken = "Undone.", undo = null, entryId = null, taskId = null) else it
        }
    }

    /** Opens the chat with a short hello, ready for typing or the mic. */
    fun openChat() {
        warmUp()
        if (_chat.value.isNotEmpty()) return
        _chat.value = listOf(
            AssistantReply(
                heard = "",
                reply = "Hi! I'm your Daysum assistant. Add a task (\u201ccall mom tomorrow 6pm\u201d), log money " +
                    "(\u201ccoffee 15\u201d), or ask me anything about your day and spending.",
                kind = AssistantReply.Kind.ANSWER,
            ),
        )
    }

    fun dismiss() {
        _chat.value = emptyList()
        c.speaker.stop()
    }

    /** Reads the reply aloud with the chosen voice and speed (if "Speak answers aloud" is on). */
    fun speak(r: AssistantReply) {
        viewModelScope.launch {
            val s = c.settingsRepository.current()
            if (s.speakReplies) c.speaker.speak(r.spoken, s.voiceName, s.speechRate)
        }
    }

    /** Called when the mic opens: loads the voice while the user is talking. */
    fun warmUp() {
        c.speaker.stop()
        viewModelScope.launch {
            val s = c.settingsRepository.current()
            if (s.speakReplies) c.speaker.warmUp(s.voiceName)
        }
    }

    fun loadTask(id: Long, onLoaded: (TaskEntity) -> Unit) {
        viewModelScope.launch { c.repository.getTask(id)?.let(onLoaded) }
    }

    fun saveTask(task: TaskEntity) {
        viewModelScope.launch { if (task.id > 0) c.repository.updateTask(task) else c.repository.addTask(task) }
    }

    private companion object {
        const val MAX_TURNS = 30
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

private val EXAMPLES = listOf(
    "Weekly report",
    "coffee 15",
    "call mom tomorrow 6pm",
    "How much did I spend today?",
    "What are my tasks today?",
)

/** Next questions that make sense after [q] — tapping one continues the same conversation. */
private fun suggestionsFor(q: Question?): List<String> = when (q) {
    is Question.Summary -> listOf(
        "Where did my money go?",
        "Compare",
        if (q.period == AskPeriod.WEEK) "What about last week?" else if (q.period == AskPeriod.MONTH) "What about last month?" else "This month",
        "And income?",
    )
    is Question.Spent -> listOf("What about last month?", "Where did my money go?", "Weekly report")
    is Question.TopCategories -> listOf("Compare", "And food?", "Monthly report")
    is Question.Compare -> listOf("Where did my money go?", "Weekly report")
    is Question.Earned -> listOf("What about last month?", "Monthly report")
    is Question.Tasks -> listOf("And tomorrow?", "Weekly report")
    Question.Balance, Question.BudgetLeft -> listOf("How much did I spend this month?", "Monthly report")
    Question.Help -> EXAMPLES
    null -> EXAMPLES
}

/**
 * The assistant as a conversation: what you said, what Daysum did or answered, and a box to
 * keep going by typing or speaking. Follow-ups keep the topic of the previous question.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantSheet(
    chat: List<AssistantReply>,
    thinking: Boolean,
    speakOn: Boolean,
    onToggleSpeak: () -> Unit,
    onDismiss: () -> Unit,
    onUndo: (AssistantReply) -> Unit,
    onEdit: (AssistantReply) -> Unit,
    onMic: () -> Unit,
    onSend: (String) -> Unit,
) {
    val c = Tracker.colors
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val listState = rememberLazyListState()
    var input by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(chat.size, thinking) {
        val last = chat.size + (if (thinking) 1 else 0) - 1
        if (last >= 0) listState.animateScrollToItem(last)
    }
    fun send() {
        val t = input.trim()
        if (t.isNotEmpty()) {
            onSend(t)
            input = ""
        }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = c.card) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                Box(
                    Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text("Daysum assistant", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                // Talk back: Yes / No, right where you need it.
                Row(
                    Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (speakOn) MaterialTheme.colorScheme.primaryContainer else c.card2)
                        .clickable(onClickLabel = if (speakOn) "Turn talk back off" else "Turn talk back on", onClick = onToggleSpeak)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        if (speakOn) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                        contentDescription = null,
                        tint = if (speakOn) MaterialTheme.colorScheme.primary else c.faint,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (speakOn) "Talk back: Yes" else "Talk back: No",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (speakOn) MaterialTheme.colorScheme.primary else c.faint,
                    )
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(chat) { i, turn ->
                    Turn(
                        turn = turn,
                        showActions = i == chat.lastIndex,
                        onUndo = { onUndo(turn) },
                        onEdit = { onEdit(turn) },
                    )
                }
                if (thinking) {
                    item(key = "thinking") {
                        Text(
                            "…",
                            style = MaterialTheme.typography.titleLarge,
                            color = c.faint,
                            modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(c.card2).padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            // Suggested next questions for this conversation.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                suggestionsFor(chat.lastOrNull { it.question != null }?.question).forEach { s ->
                    SuggestionChip(onClick = { onSend(s) }, label = { Text(s) })
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(300) },
                    placeholder = { Text("Ask a follow-up or add something") },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { send() }),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(onClickLabel = if (input.isBlank()) "Speak" else "Send") { if (input.isBlank()) onMic() else send() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (input.isBlank()) Icons.Rounded.Mic else Icons.AutoMirrored.Rounded.Send,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

@Composable
private fun Turn(turn: AssistantReply, showActions: Boolean, onUndo: () -> Unit, onEdit: () -> Unit) {
    val c = Tracker.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (turn.heard.isNotBlank()) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Text(
                turn.heard,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .widthIn(max = 290.dp)
                    .clip(RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        val (icon, tint) = kindStyle(turn.kind)
        Row(verticalAlignment = Alignment.Top) {
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(
                turn.reply,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp))
                    .background(c.card2)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        if (showActions && (turn.undo != null || turn.entryId != null || turn.taskId != null)) {
            Row(Modifier.padding(start = 38.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (turn.undo != null) {
                    OutlinedButton(onClick = onUndo, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Undo")
                    }
                }
                if (turn.entryId != null || turn.taskId != null) {
                    OutlinedButton(onClick = onEdit, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Edit")
                    }
                }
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
