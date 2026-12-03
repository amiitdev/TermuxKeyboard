package com.amiitdev.termuxkeyboard

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings

/**
 * Non-blocking haptics for the IME.
 *
 * Everything that requires a binder or content-resolver round trip (hasVibrator,
 * the system vibration setting) is done once at construction or when the keyboard
 * starts — never on the per-keystroke path. Preferences are kept in memory by
 * SharedPreferences, so reading them here is just a map lookup.
 */
class HapticEngine(context: Context) {

    enum class Kind { NORMAL, SPECIAL, STRONG }

    private val prefs: SharedPreferences =
        context.getSharedPreferences("keyboard_haptics", Context.MODE_PRIVATE)

    private val resolver = context.contentResolver

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val hasVibrator = vibrator?.hasVibrator() == true

    /** Cached; refreshed in onStartInputView, not on every tap. */
    @Volatile
    private var systemVibrationOn = readSystemVibrationSetting()

    val isEnabled: Boolean get() = prefs.getBoolean(KEY_ENABLED, true)

    val intensity: Int get() = prefs.getInt(KEY_INTENSITY, DEFAULT_INTENSITY)

    fun refreshSystemSetting() {
        systemVibrationOn = readSystemVibrationSetting()
    }

    private fun readSystemVibrationSetting(): Boolean = try {
        Settings.System.getInt(resolver, Settings.System.VIBRATE_ON, -1) != 0
    } catch (_: Exception) {
        true // Unset or unreadable: assume the user allows vibration.
    }

    /**
     * Two sharp pulses with a very short gap read as a "click" instead of the old
     * long, soft buzz. Called only after the character has been committed.
     */
    fun tap(kind: Kind) {
        if (!isEnabled || !hasVibrator || !systemVibrationOn) return
        val v = vibrator ?: return

        val (attack, release, baseAmplitude) = when (kind) {
            Kind.NORMAL -> Triple(18L, 26L, 235)
            Kind.SPECIAL -> Triple(22L, 34L, 245)
            Kind.STRONG -> Triple(28L, 52L, 255)
        }
        val scale = when (intensity) {
            0 -> 0.85f
            1 -> 1.0f
            else -> 1.15f
        }
        val amplitude = (baseAmplitude * scale).toInt().coerceIn(1, 255)
        val a = (attack * scale).toLong().coerceAtLeast(8L)
        val r = (release * scale).toLong().coerceAtLeast(10L)

        try {
            val effect = VibrationEffect.createWaveform(
                longArrayOf(0, a, 8, r),
                intArrayOf(0, amplitude, 0, (amplitude * 0.65).toInt().coerceAtLeast(1)),
                -1
            )
            v.vibrate(effect)
        } catch (_: Exception) {
            // Haptics are cosmetic; never let a failure break typing.
        }
    }

    companion object {
        const val KEY_ENABLED = "enabled"
        const val KEY_INTENSITY = "intensity"
        const val DEFAULT_INTENSITY = 1
    }
}
