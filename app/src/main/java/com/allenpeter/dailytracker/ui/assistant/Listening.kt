package com.allenpeter.dailytracker.ui.assistant

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.allenpeter.dailytracker.ui.theme.Tracker

/** What the listening card shows. */
private class ListenState {
    var open by mutableStateOf(false)
    var words by mutableStateOf("")
    var level by mutableFloatStateOf(0f)
    var offline by mutableStateOf(false)
    var hint by mutableStateOf("Listening… speak now")
}

/**
 * Daysum's own listening card: shows your words live as you speak and works offline on phones
 * that have on-device speech recognition (most Android 12+ phones once the English pack is
 * downloaded). Falls back to the phone's usual voice-typing screen when that isn't possible.
 * Returns the function that starts listening.
 */
@Composable
fun rememberSpeechInput(onText: (String) -> Unit, onProblem: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val latestText by rememberUpdatedState(onText)
    val latestProblem by rememberUpdatedState(onProblem)
    val ui = remember { ListenState() }
    var recognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    // The phone's own voice-typing screen: the fallback.
    val popup = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val text = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !text.isNullOrBlank()) latestText(text)
    }
    fun openPopup() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a task, an expense, or ask a question")
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        try {
            popup.launch(intent)
        } catch (e: ActivityNotFoundException) {
            latestProblem("Voice input isn't available on this phone. Turn on Google voice typing, or type instead.")
        }
    }

    fun close() {
        recognizer?.let { r -> runCatching { r.cancel() }; runCatching { r.destroy() } }
        recognizer = null
        ui.open = false
        ui.words = ""
        ui.level = 0f
    }

    fun begin(offline: Boolean) {
        close()
        val r = create(context, offline) ?: run {
            if (offline) begin(false) else openPopup()
            return
        }
        recognizer = r
        ui.offline = offline
        ui.hint = "Listening… speak now"
        ui.open = true
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { ui.hint = "Listening… speak now" }
            override fun onBeginningOfSpeech() { ui.hint = "Listening…" }
            override fun onRmsChanged(rmsdB: Float) { ui.level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { ui.hint = "Got it…" }
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }?.let { ui.words = it }
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.ifBlank { null } ?: ui.words.ifBlank { null }
                close()
                if (text != null) latestText(text) else latestProblem("I didn't catch that. Tap the mic and try again.")
            }
            override fun onError(error: Int) {
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                        val heard = ui.words
                        close()
                        if (heard.isNotBlank()) latestText(heard) else latestProblem("I didn't hear anything. Tap the mic and try again.")
                    }
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        close()
                        openPopup()
                    }
                    else -> {
                        // On-device English not ready (or busy): try the regular recognizer, then the popup.
                        if (offline) begin(false) else {
                            close()
                            openPopup()
                        }
                    }
                }
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        runCatching { r.startListening(intent) }.onFailure {
            if (offline) begin(false) else {
                close()
                openPopup()
            }
        }
    }

    fun startOwn() = begin(offline = onDeviceAvailable(context))

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startOwn() else openPopup()
    }

    DisposableEffect(Unit) { onDispose { close() } }

    if (ui.open) {
        ListeningCard(
            words = ui.words,
            hint = ui.hint,
            level = ui.level,
            offline = ui.offline,
            onDone = { runCatching { recognizer?.stopListening() } },
            onCancel = { close() },
        )
    }

    return remember {
        {
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            when {
                !SpeechRecognizer.isRecognitionAvailable(context) && !onDeviceAvailable(context) -> openPopup()
                hasMic -> startOwn()
                else -> micPermission.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
}

/** True when this phone can recognise speech without the internet (Android 12+ with the language pack). */
private fun onDeviceAvailable(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) onDeviceAvailable31(context) else false

@androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
private fun onDeviceAvailable31(context: Context): Boolean =
    try {
        SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    } catch (e: Exception) {
        false
    }

@androidx.annotation.RequiresApi(Build.VERSION_CODES.S)
private fun createOnDevice(context: Context): SpeechRecognizer? =
    try {
        SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
    } catch (e: Exception) {
        null
    }

private fun create(context: Context, offline: Boolean): SpeechRecognizer? = try {
    if (offline && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        createOnDevice(context)
    } else if (SpeechRecognizer.isRecognitionAvailable(context)) {
        SpeechRecognizer.createSpeechRecognizer(context)
    } else {
        null
    }
} catch (e: Exception) {
    null
}

@Composable
private fun ListeningCard(words: String, hint: String, level: Float, offline: Boolean, onDone: () -> Unit, onCancel: () -> Unit) {
    val c = Tracker.colors
    val pulse = rememberInfiniteTransition(label = "listen")
    val breathe by pulse.animateFloat(1f, 1.12f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "breathe")
    val voice by animateFloatAsState(1f + level * 0.45f, tween(120), label = "level")
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(c.card)
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(120.dp)) {
                Box(
                    Modifier
                        .size(96.dp)
                        .scale(maxOf(breathe, voice))
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                )
                Box(
                    Modifier.size(68.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(onClickLabel = "Done", onClick = onDone),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(32.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(hint, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Text(
                words.ifBlank { "Try “coffee 15”, “call mom tomorrow 6pm” or “how much did I spend this week?”" },
                style = if (words.isBlank()) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                color = if (words.isBlank()) c.faint else MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.heightIn(min = 48.dp),
            )
            if (offline) {
                Spacer(Modifier.height(6.dp))
                Text("Works offline on this phone", style = MaterialTheme.typography.labelSmall, color = c.faint)
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onCancel) { Text("Cancel") }
                TextButton(onClick = onDone) { Text("Done") }
            }
        }
    }
}
