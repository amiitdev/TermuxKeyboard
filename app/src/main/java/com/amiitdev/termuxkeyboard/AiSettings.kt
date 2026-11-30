package com.amiitdev.termuxkeyboard

/** Shared preference keys for the on-device AI features. */
object AiSettings {
    const val PREFS = "keyboard_ai"
    const val KEY_NEXT_WORD = "next_word_enabled"
    const val KEY_AUTOCORRECT = "autocorrect_enabled"

    const val DEFAULT_NEXT_WORD = true
    const val DEFAULT_AUTOCORRECT = true
}
