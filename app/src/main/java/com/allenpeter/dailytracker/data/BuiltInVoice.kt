package com.allenpeter.dailytracker.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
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
    var onFailure: ((text: String, error: Throwable) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<File>()
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var requestId = 0L
    private var finishedGenerating = true

    /**
     * Speaks [text]: each sentence is generated in full, saved as a short WAV file and played
     * with Android's media player, while the next sentence is being generated.
     * (Not the engine's streaming callback: its JNI lookup doesn't match how current Kotlin builds
     * lambdas, so it silently never delivers audio.)
     */
    fun speak(text: String, id: String?, speed: Float, request: Long = 0L) {
        val opt = option(id) ?: return
        val my = generation.incrementAndGet()
        main.post {
            stopPlayback()
            requestId = request
            finishedGenerating = false
        }
        worker.execute {
            if (my != generation.get()) return@execute
            try {
                val engine = engine(opt.pack)
                VoiceGuard.setStatus(context, request, "generating")
                var parts = 0
                for ((i, sentence) in sentences(text).withIndex()) {
                    if (my != generation.get()) return@execute
                    val audio = engine.generate(sentence, opt.speaker, speed.coerceIn(0.6f, 1.8f))
                    if (audio.samples.isEmpty()) continue
                    val f = File(context.cacheDir, "voice-$my-$i.wav")
                    writeWav(f, audio.samples, audio.sampleRate)
                    parts++
                    main.post { if (my == generation.get()) enqueue(f) else f.delete() }
                }
                if (parts == 0) throw IllegalStateException("The voice produced no audio")
                main.post {
                    if (my == generation.get()) {
                        finishedGenerating = true
                        if (player == null && queue.isEmpty()) done()
                    }
                }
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
        main.post { stopPlayback() }
    }

    private fun enqueue(f: File) {
        queue.addLast(f)
        if (player == null) playNext()
    }

    private fun playNext() {
        val f = queue.removeFirstOrNull()
        if (f == null) {
            player = null
            if (finishedGenerating) done()
            return
        }
        if (focus == null) requestFocus()
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(attrs)
            mp.setDataSource(f.absolutePath)
            mp.setOnCompletionListener {
                it.release()
                f.delete()
                player = null
                playNext()
            }
            mp.setOnErrorListener { p, what, extra ->
                VoiceGuard.recordError(context, "Player error $what/$extra")
                p.release()
                f.delete()
                player = null
                playNext()
                true
            }
            mp.prepare()
            mp.start()
            player = mp
            VoiceGuard.setStatus(context, requestId, "playing")
        } catch (e: Exception) {
            VoiceGuard.recordError(context, "Couldn't play: ${e.message ?: e.javaClass.simpleName}")
            runCatching { mp.release() }
            f.delete()
            player = null
            playNext()
        }
    }

    private fun done() {
        VoiceGuard.setStatus(context, requestId, "done")
        abandonFocus()
    }

    private fun stopPlayback() {
        player?.let { runCatching { it.stop() }; runCatching { it.release() } }
        player = null
        queue.forEach { it.delete() }
        queue.clear()
        abandonFocus()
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

    private fun sentences(text: String): List<String> =
        text.split(Regex("(?<=[.!?])\\s+|\\n+")).map { it.trim() }.filter { it.any(Char::isLetterOrDigit) }

    /** 16-bit mono PCM WAV. */
    private fun writeWav(f: File, samples: FloatArray, rate: Int) {
        val data = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val v = (samples[i].coerceIn(-1f, 1f) * 32767f).toInt()
            data[2 * i] = (v and 0xff).toByte()
            data[2 * i + 1] = ((v shr 8) and 0xff).toByte()
        }
        val header = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + data.size); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(data.size)
        }.array()
        f.outputStream().use {
            it.write(header)
            it.write(data)
        }
    }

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
                numThreads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 4),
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
    }
}
