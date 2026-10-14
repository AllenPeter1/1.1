package com.allenpeter.dailytracker.data

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.io.File

/**
 * Runs Daysum's built-in voice in its own process (":voice", see AndroidManifest.xml).
 * The voice uses native code; if it ever fails on a phone, only this small process stops —
 * the app keeps running and [VoiceGuard] switches answers to the phone's own voice.
 */
class VoiceService : Service() {

    private val voice: BuiltInVoice get() = BuiltInVoice.shared(applicationContext)

    override fun onCreate() {
        super.onCreate()
        voice.onFailure = { text, _ -> idle.post { fallback(text) } }
    }

    /** The phone's own voice, used only if the built-in one can't speak. */
    private var phoneTts: android.speech.tts.TextToSpeech? = null

    private fun fallback(text: String) {
        val existing = phoneTts
        if (existing != null) {
            existing.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "daysum-fallback")
            return
        }
        var created: android.speech.tts.TextToSpeech? = null
        created = android.speech.tts.TextToSpeech(applicationContext) { status ->
            if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                created?.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "daysum-fallback")
            }
        }
        phoneTts = created
    }
    private val idle = Handler(Looper.getMainLooper())
    private val stopWhenIdle = Runnable { stopSelf() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_SPEAK -> {
                val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
                if (text.isNotBlank()) {
                    voice.speak(text, intent.getStringExtra(EXTRA_VOICE), intent.getFloatExtra(EXTRA_RATE, 1f), intent.getLongExtra(EXTRA_REQUEST, 0L))
                }
            }
            ACTION_WARM_UP -> voice.warmUp(intent.getStringExtra(EXTRA_VOICE))
            ACTION_STOP -> {
                voice.stop()
                runCatching { phoneTts?.stop() }
            }
        }
        // Free the memory (~60 MB) a while after the last answer; until then answers start instantly.
        idle.removeCallbacks(stopWhenIdle)
        idle.postDelayed(stopWhenIdle, IDLE_MS)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        idle.removeCallbacks(stopWhenIdle)
        runCatching { voice.stop() }
        runCatching { phoneTts?.shutdown() }
        super.onDestroy()
    }

    companion object {
        const val ACTION_SPEAK = "com.allenpeter.dailytracker.voice.SPEAK"
        const val ACTION_WARM_UP = "com.allenpeter.dailytracker.voice.WARM_UP"
        const val ACTION_STOP = "com.allenpeter.dailytracker.voice.STOP"
        const val EXTRA_TEXT = "text"
        const val EXTRA_REQUEST = "request"
        const val EXTRA_VOICE = "voice"
        const val EXTRA_RATE = "rate"
        private const val IDLE_MS = 15 * 60_000L
    }
}

/**
 * Remembers whether the built-in voice could start on this phone. Before loading the voice
 * model a "loading" mark is written; a successful load clears it. If the voice process dies
 * while loading twice in a row, the phone's own voice is used from then on.
 * Plain files, so both processes see the same state.
 */
object VoiceGuard {
    // v2: starts fresh, so phones marked "voice failed" by slow first loads get the built-in voice back.
    private const val FILE = "voice_guard2"
    private const val MAX_FAILURES = 2

    private fun file(context: Context) = File(context.filesDir, FILE)

    private fun failures(context: Context): Int =
        runCatching { file(context).readText().trim().toInt() }.getOrDefault(0)

    fun isBroken(context: Context): Boolean = failures(context) >= MAX_FAILURES

    /** Called just before the model loads (in the voice process). */
    fun beforeLoad(context: Context) {
        runCatching { file(context).writeText((failures(context) + 1).toString()) }
    }

    /** Called after the model loaded and spoke successfully. */
    fun loaded(context: Context) {
        runCatching { file(context).writeText("0") }
    }

    /** "Try the built-in voice again" in Settings. */
    fun reset(context: Context) {
        loaded(context)
        runCatching { File(context.filesDir, "$FILE.error").delete() }
    }

    fun recordError(context: Context, message: String) {
        runCatching { File(context.filesDir, "$FILE.error").writeText(message.take(200)) }
    }

    /** What happened to the latest reply: "generating", "playing", "done" or "failed". */
    fun setStatus(context: Context, request: Long, status: String) {
        runCatching { File(context.filesDir, "$FILE.status").writeText("$request:$status") }
    }

    fun status(context: Context): Pair<Long, String>? = runCatching {
        val (id, st) = File(context.filesDir, "$FILE.status").readText().trim().split(":", limit = 2)
        id.toLong() to st
    }.getOrNull()

    /** The built-in voice didn't play in time: count it like a failed start. */
    fun silent(context: Context) {
        runCatching { file(context).writeText((failures(context) + 1).toString()) }
        recordError(context, "The built-in voice didn't play in time")
    }

    /** The last problem the built-in voice reported, for Settings; null if none. */
    fun lastError(context: Context): String? =
        runCatching { File(context.filesDir, "$FILE.error").readText().ifBlank { null } }.getOrNull()
}
