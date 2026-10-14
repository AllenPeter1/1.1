package com.allenpeter.dailytracker.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Clear, phone-independent vibrations for the app's main actions. Compose's built-in haptics use
 * the faintest system "touch" signal, which many phones mute; these use the vibrator directly.
 * Turned off with Settings → Vibration.
 */
class Haptics(private val context: Context) {

    /** Follows the phone's own "touch vibration" setting (Daysum has no switch of its own any more). */
    private val enabled: Boolean
        get() = Companion.enabled && runCatching {
            android.provider.Settings.System.getInt(context.contentResolver, android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0
        }.getOrDefault(true)

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    /** Keypad keys, tabs, chips: a tiny tick. */
    fun tick() = play(VibrationEffect.EFFECT_TICK, 12)

    /** Buttons such as + and opening a sheet: a firm click. */
    fun click() = play(VibrationEffect.EFFECT_CLICK, 22)

    /** Something was saved or a task ticked off: a satisfying double tap. */
    fun success() {
        if (!enabled) return
        val v = vibrator ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK))
            } else {
                v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 25, 70, 35), -1))
            }
        }
    }

    /** The bell: a new reminder or overdue task — ding-ding, like a little bell. */
    fun alert() {
        if (!enabled) return
        val v = vibrator ?: return
        runCatching { v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 55, 90, 55, 90, 110), -1)) }
    }

    /** Delete: one heavy bump. */
    fun heavy() = play(VibrationEffect.EFFECT_HEAVY_CLICK, 45)

    private fun play(predefined: Int, fallbackMs: Long) {
        if (!enabled) return
        val v = vibrator ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                v.vibrate(VibrationEffect.createPredefined(predefined))
            } else {
                v.vibrate(VibrationEffect.createOneShot(fallbackMs, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        }
    }

    companion object {
        /** Mirrors Settings → Vibration; set by MainActivity whenever settings change. */
        @Volatile var enabled: Boolean = true
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val context = LocalContext.current
    return remember(context) { Haptics(context.applicationContext) }
}
