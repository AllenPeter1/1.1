package com.allenpeter.dailytracker.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import com.allenpeter.dailytracker.domain.Spoken
import java.util.Locale

/**
 * Reads the assistant's answers aloud.
 *
 * Why it sounds natural: it prefers Google's speech engine (many phones default to a basic,
 * robotic one), picks the best-quality English voice that's installed on the phone (or the
 * one the user chose in Settings), and speaks at a natural pace. One instance for the whole app.
 */
class Speaker(private val context: Context) {

    data class VoiceOption(val name: String, val label: String, val detail: String)

    private val main = Handler(Looper.getMainLooper())

    /** Daysum's own natural voice (Jenny, Indian English voices …), used unless the user picks a phone voice. */
    val builtIn = BuiltInVoice(context)

    /** The built-in voice is bundled and hasn't failed to start on this phone. */
    fun builtInReady(): Boolean = builtIn.isAvailable() && !VoiceGuard.isBroken(context)

    private var serviceUsed = false

    /** The built-in voice runs in its own process (VoiceService), so a failure there can't close the app. */
    private fun send(action: String, text: String? = null, voice: String? = null, rate: Float = 1f, request: Long = 0L) {
        runCatching {
            context.startService(
                android.content.Intent(context, VoiceService::class.java)
                    .setAction(action)
                    .putExtra(VoiceService.EXTRA_TEXT, text)
                    .putExtra(VoiceService.EXTRA_VOICE, voice)
                    .putExtra(VoiceService.EXTRA_RATE, rate)
                    .putExtra(VoiceService.EXTRA_REQUEST, request),
            )
            serviceUsed = true
        }
    }

    /** Loads the chosen voice in the background so the first reply comes out without a pause. */
    fun warmUp(voiceName: String?) {
        if (BuiltInVoice.isBuiltIn(voiceName) && builtInReady()) send(VoiceService.ACTION_WARM_UP, voice = voiceName)
        // Also get the phone's voice ready, so a fallback starts instantly too.
        withTts { }
    }
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: ((TextToSpeech) -> Unit)? = null

    /** True when Google's engine is installed (the most natural voices on Android). */
    fun hasGoogleEngine(): Boolean =
        runCatching { context.packageManager.getPackageInfo(GOOGLE_TTS, 0) }.isSuccess

    private fun withTts(block: (TextToSpeech) -> Unit) {
        main.post {
            val t = tts
            if (t != null && ready) {
                runCatching { block(t) }
                return@post
            }
            pending = block
            if (t == null) {
                tts = TextToSpeech(
                    context.applicationContext,
                    { status ->
                        main.post {
                            ready = status == TextToSpeech.SUCCESS
                            val p = pending
                            pending = null
                            val engine = tts
                            if (ready && p != null && engine != null) runCatching { p(engine) }
                        }
                    },
                    if (hasGoogleEngine()) GOOGLE_TTS else null,
                )
            }
        }
    }

    fun speak(text: String, voiceName: String?, rate: Float) {
        val clean = Spoken.clean(text)
        if (BuiltInVoice.isBuiltIn(voiceName) && builtInReady()) {
            main.post { runCatching { tts?.stop() } }
            val request = System.currentTimeMillis()
            send(VoiceService.ACTION_SPEAK, clean, voiceName, rate, request)
            // Like a person answering: if the built-in voice isn't talking within ~2 seconds (say it's
            // still loading after the phone restarted), the phone's own voice answers instead.
            watchdog?.let { main.removeCallbacks(it) }
            val check = Runnable {
                watchdog = null
                val st = VoiceGuard.status(context)
                val started = st != null && st.first == request && st.second in setOf("playing", "done", "failed")
                if (!started) {
                    // Only this answer switches voice; the built-in one keeps loading for the next.
                    send(VoiceService.ACTION_STOP)
                    speakWithPhone(clean, null, rate)
                }
            }
            watchdog = check
            main.postDelayed(check, WATCHDOG_MS)
            return
        }
        if (serviceUsed) send(VoiceService.ACTION_STOP)
        speakWithPhone(clean, voiceName?.takeIf { !BuiltInVoice.isBuiltIn(it) && it != PHONE_AUTO }, rate)
    }

    private fun speakWithPhone(clean: String, phoneVoice: String?, rate: Float) = withTts { t ->
        apply(t, phoneVoice, rate)
        t.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "daysum-reply")
    }

    private var watchdog: Runnable? = null

    fun stop() {
        watchdog?.let { main.removeCallbacks(it) }
        watchdog = null
        if (serviceUsed) send(VoiceService.ACTION_STOP)
        main.post { runCatching { tts?.stop() } }
    }

    /** Built-in voices first, then "your phone's voice" and the phone's installed English voices. */
    fun allVoices(onResult: (List<VoiceOption>) -> Unit) {
        val own = if (builtInReady()) {
            BuiltInVoice.OPTIONS.map { VoiceOption(it.id, it.name, it.detail + " · built in") }
        } else {
            emptyList()
        }
        val auto = VoiceOption(PHONE_AUTO, "Your phone's voice", "Uses the phone's own speech engine")
        onResult(own + auto) // show the built-in voices straight away
        voices { phone -> onResult(own + auto + phone) }
    }

    /** English voices on this phone, best first, for the Settings picker. */
    fun voices(onResult: (List<VoiceOption>) -> Unit) = withTts { t ->
        val list = englishVoices(t).sortedByDescending(::score)
        val perCountry = HashMap<String, Int>()
        onResult(
            list.map { v ->
                val country = v.locale.getDisplayCountry(Locale.ENGLISH).ifBlank { "Default" }
                val n = (perCountry[country] ?: 0) + 1
                perCountry[country] = n
                VoiceOption(
                    name = v.name,
                    label = "Phone · $country English $n",
                    detail = listOf(
                        if (v.quality >= Voice.QUALITY_HIGH) "Natural" else "Standard",
                        if (v.isNetworkConnectionRequired) "needs internet" else "works offline",
                    ).joinToString(" · "),
                )
            },
        )
    }

    private fun apply(t: TextToSpeech, voiceName: String?, rate: Float) {
        val voices = englishVoices(t)
        val chosen = voiceName?.let { n -> voices.firstOrNull { it.name == n } } ?: voices.maxByOrNull(::score)
        if (chosen != null && t.voice?.name != chosen.name) runCatching { t.voice = chosen }
        if (chosen == null) runCatching { t.language = Locale.US }
        t.setSpeechRate(rate.coerceIn(0.6f, 1.8f))
        t.setPitch(1.0f)
    }

    private fun englishVoices(t: TextToSpeech): List<Voice> =
        runCatching { t.voices?.toList() }.getOrNull().orEmpty().filter { v ->
            v.locale.language == "en" && !v.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
        }

    /** Higher is better: the phone's own English accent, high quality, works offline, not a legacy voice. */
    private fun score(v: Voice): Int {
        var s = v.quality
        val country = Locale.getDefault().country
        if (country.isNotEmpty() && v.locale.country == country) s += 300
        s += when (v.locale.country) {
            "IN" -> 70
            "US" -> 60
            "GB" -> 50
            else -> 0
        }
        if (v.isNetworkConnectionRequired) s -= 150
        if (v.name.contains("legacy", ignoreCase = true)) s -= 500
        return s
    }

    companion object {
        const val GOOGLE_TTS = "com.google.android.tts"
        /** A little quicker than the engine's normal pace — sounds more like a person talking. */
        const val DEFAULT_RATE = 1.2f
        const val PHONE_AUTO = "phone:auto"
        /** The longest pause before an answer is heard. */
        private const val WATCHDOG_MS = 2_200L
    }
}
