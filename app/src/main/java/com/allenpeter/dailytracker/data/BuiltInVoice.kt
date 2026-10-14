package com.allenpeter.dailytracker.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Daysum's own voice: neural text-to-speech that runs on the phone (sherpa-onnx + Piper voices),
 * so it sounds the same on every phone, needs no internet and no Google services.
 * Each sentence plays as soon as it's ready, while the next one is generated.
 */
class BuiltInVoice(private val context: Context) {

    data class Option(val id: String, val pack: String, val speaker: Int, val name: String, val detail: String)

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "daysum-voice") }
    private val generation = AtomicInteger(0)
    private var tts: OfflineTts? = null
    private var loadedPack: String? = null

    /** False if the build didn't include the voice files (then the phone's own voice is used). */
    fun isAvailable(): Boolean =
        runCatching { context.assets.list("voices/jenny")?.contains("model.onnx") == true }.getOrDefault(false)

    fun option(id: String?): Option? = OPTIONS.firstOrNull { it.id == (id ?: DEFAULT_ID) }

    /** Loads the model in the background so the first answer isn't delayed. */
    fun warmUp(id: String?) {
        val opt = option(id) ?: return
        if (!isAvailable()) return
        worker.execute { runCatching { engine(opt.pack) } }
    }

    /** Called (on the voice thread) when the built-in voice can't speak, so the caller can fall back. */
    @Volatile var onFailure: ((text: String, error: Throwable) -> Unit)? = null

    /** Plays the audio straight to the speaker as it's made (no files, no gaps, starts quickly). */
    private val playThread = Executors.newSingleThreadExecutor { r -> Thread(r, "daysum-play").apply { priority = Thread.MAX_PRIORITY } }
    @Volatile private var track: AudioTrack? = null
    private var trackRate = 0
    private var written = 0L
    private var playingGeneration = -1
    private var focus: AudioFocusRequest? = null

    /**
     * Speaks [text]. The first part is kept short (up to the first comma) so the voice starts
     * almost immediately; while one part plays, the next one is being generated.
     * (Not the engine's streaming callback: its JNI lookup doesn't match how current Kotlin builds
     * lambdas, so it silently never delivers audio.)
     */
    fun speak(text: String, id: String?, speed: Float, request: Long = 0L) {
        val opt = option(id) ?: return
        val my = generation.incrementAndGet()
        halt()
        worker.execute {
            if (my != generation.get()) return@execute
            try {
                val engine = engine(opt.pack)
                if (my != generation.get()) return@execute
                VoiceGuard.setStatus(context, request, "generating")
                var parts = 0
                for (chunk in chunks(text)) {
                    if (my != generation.get()) return@execute
                    val audio = engine.generate(chunk, opt.speaker, speed.coerceIn(0.6f, 1.8f))
                    if (audio.samples.isEmpty()) continue
                    parts++
                    val samples = audio.samples
                    val rate = audio.sampleRate
                    playThread.execute { play(my, request, samples, rate) }
                }
                if (parts == 0) throw IllegalStateException("The voice produced no audio")
                playThread.execute { finish(my, request) }
            } catch (e: Throwable) {
                Log.w(TAG, "Built-in voice failed", e)
                VoiceGuard.recordError(context, e.message ?: e.javaClass.simpleName)
                VoiceGuard.setStatus(context, request, "failed")
                onFailure?.invoke(text, e)
            }
        }
    }

    fun stop() {
        generation.incrementAndGet()
        halt()
    }

    /** Silences whatever is playing right now (safe from any thread). */
    private fun halt() {
        track?.let { t -> runCatching { t.pause(); t.flush() } }
        playThread.execute {
            written = 0
            abandonFocus()
        }
    }

    private fun play(my: Int, request: Long, samples: FloatArray, rate: Int) {
        if (my != generation.get()) return
        val t = trackFor(rate) ?: return
        if (playingGeneration != my) {
            // A new answer: drop anything left over from the one before.
            runCatching { t.pause(); t.flush() }
            written = 0
            playingGeneration = my
        }
        if (focus == null) requestFocus()
        if (t.playState != AudioTrack.PLAYSTATE_PLAYING) runCatching { t.play() }
        VoiceGuard.setStatus(context, request, "playing")
        // Short silence between parts so sentences don't run into each other.
        val gap = FloatArray(rate / 12)
        for (block in listOf(samples, gap)) {
            var off = 0
            while (off < block.size) {
                if (my != generation.get()) return
                val n = t.write(block, off, minOf(4096, block.size - off), AudioTrack.WRITE_BLOCKING)
                if (n <= 0) return
                off += n
                written += n
            }
        }
    }

    /** Waits for the last part to finish playing, then gives the sound back to other apps. */
    private fun finish(my: Int, request: Long) {
        val t = track ?: return
        val deadline = System.currentTimeMillis() + 60_000
        while (my == generation.get() && System.currentTimeMillis() < deadline) {
            val head = runCatching { t.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(written)
            if (head >= written) break
            Thread.sleep(40)
        }
        if (my != generation.get()) return
        runCatching { t.pause(); t.flush() }
        written = 0
        VoiceGuard.setStatus(context, request, "done")
        abandonFocus()
    }

    private fun trackFor(rate: Int): AudioTrack? {
        val existing = track
        if (existing != null && trackRate == rate) return existing
        existing?.let { runCatching { it.release() } }
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        return runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
                )
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(maxOf(min, rate / 5 * 4))
                .build()
        }.onFailure { VoiceGuard.recordError(context, "Couldn't open audio: ${it.message}") }
            .getOrNull()
            ?.also {
                track = it
                trackRate = rate
                written = 0
            }
    }

    /** Lowers music from other apps while Daysum talks, then gives it back. */
    private fun requestFocus() {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .build()
        runCatching { am.requestAudioFocus(req) }
        focus = req
    }

    private fun abandonFocus() {
        val req = focus ?: return
        focus = null
        runCatching { context.getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(req) }
    }

    /**
     * Sentences, with the first one cut at its first comma (when it's long) so speech starts
     * sooner, and very long sentences cut at commas so each part is quick to make.
     */
    internal fun chunks(text: String): List<String> {
        val out = mutableListOf<String>()
        for (s in sentences(text)) {
            val limit = if (out.isEmpty()) 40 else 140
            if (s.length <= limit) {
                out += s
                continue
            }
            var rest = s
            while (rest.length > limit) {
                val cut = rest.indexOf(", ", startIndex = 12).takeIf { it in 12..(limit + 40) } ?: break
                out += rest.substring(0, cut + 1)
                rest = rest.substring(cut + 2)
            }
            if (rest.isNotBlank()) out += rest
        }
        return out
    }

    private fun sentences(text: String): List<String> =
        text.split(Regex("(?<=[.!?])\\s+|\\n+")).map { it.trim() }.filter { it.any(Char::isLetterOrDigit) }

    private fun engine(pack: String): OfflineTts {
        val current = tts
        if (current != null && loadedPack == pack) return current
        current?.let { runCatching { it.release() } }
        tts = null
        VoiceGuard.beforeLoad(context)
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = "voices/$pack/model.onnx",
                    tokens = "voices/$pack/tokens.txt",
                    dataDir = espeakDir(),
                ),
                numThreads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
                debug = false,
                provider = "cpu",
            ),
            maxNumSentences = 1,
        )
        return OfflineTts(context.assets, config).also {
            tts = it
            loadedPack = pack
            VoiceGuard.loaded(context)
        }
    }

    /** The pronunciation data must be real files, so it's copied out of the app once (~2 MB). */
    private fun espeakDir(): String {
        val root = File(context.filesDir, "voices")
        val dir = File(root, "espeak-ng-data")
        val marker = File(root, ".ready-$DATA_VERSION")
        if (!marker.exists() || !dir.isDirectory) {
            root.deleteRecursively()
            copyAssets("voices/espeak-ng-data", dir)
            root.mkdirs()
            marker.createNewFile()
        }
        return dir.absolutePath
    }

    private fun copyAssets(path: String, dest: File) {
        val children = context.assets.list(path).orEmpty()
        if (children.isEmpty()) {
            dest.parentFile?.mkdirs()
            context.assets.open(path).use { input -> dest.outputStream().use { input.copyTo(it) } }
        } else {
            dest.mkdirs()
            children.forEach { copyAssets("$path/$it", File(dest, it)) }
        }
    }

    companion object {
        private const val TAG = "BuiltInVoice"
        /** Bump when the bundled pronunciation data changes, so phones copy it again. */
        private const val DATA_VERSION = 1

        const val DEFAULT_ID = "builtin:jenny"

        /** Speaker numbers are positions in the L2-ARCTIC voice pack (Hindi-speaking English speakers). */
        val OPTIONS = listOf(
            Option("builtin:jenny", "jenny", 0, "Jenny (Dioco)", "Woman · clear, neutral British English"),
            Option("builtin:priya", "indian", 2, "Priya", "Woman · Indian English"),
            Option("builtin:ananya", "indian", 9, "Ananya", "Woman · Indian English"),
            Option("builtin:arjun", "indian", 10, "Arjun", "Man · Indian English"),
            Option("builtin:rohan", "indian", 19, "Rohan", "Man · Indian English"),
        )

        /** Shown under the voice list; Jenny's licence asks for this credit. */
        const val CREDITS = "Voices: Jenny (Dioco) · Indian voices from the L2-ARCTIC corpus (CC BY-NC 4.0) · " +
            "voice engine: sherpa-onnx (Apache 2.0) with Piper models."

        fun isBuiltIn(id: String?): Boolean = id == null || id.startsWith("builtin:")

        @Volatile private var shared: BuiltInVoice? = null

        /** One voice per process, so the loaded model survives between answers. */
        fun shared(context: Context): BuiltInVoice =
            shared ?: synchronized(this) { shared ?: BuiltInVoice(context.applicationContext).also { shared = it } }
    }
}
