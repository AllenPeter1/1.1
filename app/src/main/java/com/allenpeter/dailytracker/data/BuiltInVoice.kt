package com.allenpeter.dailytracker.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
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
 * Audio is streamed while it's generated, so speech starts almost immediately.
 */
class BuiltInVoice(private val context: Context) {

    data class Option(val id: String, val pack: String, val speaker: Int, val name: String, val detail: String)

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "daysum-voice") }
    private val generation = AtomicInteger(0)
    private var tts: OfflineTts? = null
    private var loadedPack: String? = null
    @Volatile private var track: AudioTrack? = null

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

    fun speak(text: String, id: String?, speed: Float) {
        val opt = option(id) ?: return
        val my = generation.incrementAndGet()
        halt()
        worker.execute {
            if (my != generation.get()) return@execute
            try {
                val engine = engine(opt.pack)
                val out = openTrack(engine.sampleRate())
                engine.generateWithCallback(text, opt.speaker, speed.coerceIn(0.6f, 1.8f)) { samples ->
                    write(out, samples, my)
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Built-in voice failed", e)
                VoiceGuard.recordError(context, e.message ?: e.javaClass.simpleName)
                onFailure?.invoke(text, e)
            }
        }
    }

    fun stop() {
        generation.incrementAndGet()
        halt()
    }

    /** Writes without ever blocking forever, so "stop" always takes effect. Returns 0 to stop generating. */
    private fun write(out: AudioTrack, samples: FloatArray, my: Int): Int {
        var offset = 0
        while (offset < samples.size) {
            if (my != generation.get()) return 0
            val n = out.write(samples, offset, samples.size - offset, AudioTrack.WRITE_NON_BLOCKING)
            if (n < 0) return 0
            offset += n
            if (n == 0) Thread.sleep(8)
        }
        return 1
    }

    private fun halt() {
        track?.let { runCatching { it.pause(); it.flush() } }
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

    private fun openTrack(rate: Int): AudioTrack {
        track?.let { t ->
            if (t.sampleRate == rate && t.state == AudioTrack.STATE_INITIALIZED) {
                t.play()
                return t
            }
            runCatching { t.release() }
        }
        val attributes = AudioAttributes.Builder()
            // Media volume: the volume people actually turn up. (The "assistant" stream is silent on some phones.)
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
            .setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .build()
        val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val t = AudioTrack(attributes, format, maxOf(min, rate) * 2, AudioTrack.MODE_STREAM, AudioManager.AUDIO_SESSION_ID_GENERATE)
        t.play()
        track = t
        return t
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
