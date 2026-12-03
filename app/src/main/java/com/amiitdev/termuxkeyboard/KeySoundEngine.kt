package com.amiitdev.termuxkeyboard

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.SoundPool
import java.util.concurrent.Executors

/**
 * Short, synthesized key-click sound. The sample is loaded off the main thread and
 * playback is fire-and-forget: it is always started *after* the character has been
 * committed, so audio can never delay typing.
 */
class KeySoundEngine(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    @Volatile
    private var soundId = 0

    private val loader = Executors.newSingleThreadExecutor { Thread(it, "kb-sound-load") }

    init {
        loader.execute {
            try {
                soundId = pool.load(context, R.raw.key_click, 1)
            } catch (_: Exception) {
                soundId = 0
            }
        }
    }

    val isEnabled: Boolean get() = prefs.getBoolean(KEY_ENABLED, true)

    fun play() {
        if (!isEnabled) return
        val id = soundId
        if (id == 0) return
        try {
            pool.play(id, 0.5f, 0.5f, 1, 0, 1f)
        } catch (_: Exception) {
            // A sound failure must never affect input.
        }
    }

    fun release() {
        loader.shutdownNow()
        try {
            pool.release()
        } catch (_: Exception) {
        }
    }

    companion object {
        const val PREFS = "keyboard_sound"
        const val KEY_ENABLED = "enabled"
    }
}
