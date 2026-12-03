package com.amiitdev.termuxkeyboard

/** Preferences for the UNIVERSAL AI REPLY feature. */
object AiReplySettings {
    const val PREFS = "keyboard_ai_reply"

    const val KEY_ENABLED = "bridge_enabled"
    const val KEY_BRIDGE_URL = "bridge_url"
    const val KEY_BRIDGE_TOKEN = "bridge_token"
    const val KEY_MODEL = "model"
    const val KEY_STYLE = "style"
    const val KEY_CUSTOM = "custom_instructions"

    // Same base URL / model shape AmiAI uses for the phone-local OpenCode bridge.
    const val DEFAULT_ENABLED = true
    const val DEFAULT_URL = "http://127.0.0.1:8130/v1"
    const val DEFAULT_MODEL = "opencode-free/deepseek-v4.1-flash-free"
    const val DEFAULT_STYLE = 0
    const val DEFAULT_CUSTOM = ""

    const val TIMEOUT_MS = 90_000
}
