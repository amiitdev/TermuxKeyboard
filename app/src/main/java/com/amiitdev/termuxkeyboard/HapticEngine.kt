package com.amiitdev.termuxkeyboard

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log

/**
 * Cached, non-blocking haptics for the IME. The Vibrator instance is created once for the
 * lifetime of the keyboard; preferences are read on each tap so settings changes apply
 * immediately. Defaults: ON, Light.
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

    val isEnabled: Boolean get() = prefs.getBoolean(KEY_ENABLED, true)

    val intensity: Int get() = prefs.getInt(KEY_INTENSITY, 0)

    fun tap(kind: Kind) {
        if (!isEnabled) return
        // Respect a globally disabled vibration setting only when it is explicitly set.
        val vibrationSetting = try {
            Settings.System.getInt(resolver, Settings.System.VIBRATE_ON, -1)
        } catch (_: Exception) {
            -1
        }
        if (vibrationSetting == 0) return

        val base = when (kind) {
            Kind.NORMAL -> Pair(42L, 235)
            Kind.SPECIAL -> Pair(48L, 245)
            Kind.STRONG -> Pair(60L, 255)
        }
        val scale = when (intensity) {
            0 -> 0.9f
            1 -> 1.0f
            else -> 1.15f
        }
        val duration = (base.first * scale).toLong().coerceAtLeast(12L)
        val amplitude = (base.second * scale).toInt().coerceIn(1, 255)

        val v = vibrator
        Log.d(TAG, "tap=$kind enabled=$isEnabled intensity=$intensity hasVibrator=${v?.hasVibrator()} d=$duration a=$amplitude")
        if (v == null || !v.hasVibrator()) return
        try {
            val effect = if (kind == Kind.STRONG && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // Two crisp pulses read as clearly stronger than a single long buzz.
                val first = duration / 2
                VibrationEffect.createWaveform(
                    longArrayOf(0, first, 25, first),
                    intArrayOf(0, amplitude, 0, amplitude),
                    -1
                )
            } else {
                VibrationEffect.createOneShot(duration, amplitude)
            }
            v.vibrate(effect)
        } catch (e: Exception) {
            Log.w(TAG, "vibrate failed: ${e.message}")
        }
    }

    companion object {
        const val KEY_ENABLED = "enabled"
        const val KEY_INTENSITY = "intensity"
        private const val TAG = "KB-Haptics"
    }
}
