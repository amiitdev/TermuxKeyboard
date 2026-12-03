package com.amiitdev.termuxkeyboard

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** Setup and preferences screen, themed to match the keyboard itself. */
class MainActivity : Activity() {

    companion object {
        private const val REQ_RECORD_AUDIO = 7
        private const val DEFAULT_HEIGHT = 44
        private const val MIN_HEIGHT = 36
        private const val MAX_HEIGHT = 60
        private const val DEFAULT_WIDTH = 100
    }

    private lateinit var statusText: TextView

    private val hapticPrefs by lazy { getSharedPreferences("keyboard_haptics", MODE_PRIVATE) }
    private val soundPrefs by lazy { getSharedPreferences(KeySoundEngine.PREFS, MODE_PRIVATE) }
    private val themePrefs by lazy { getSharedPreferences("keyboard_theme", MODE_PRIVATE) }
    private val sizePrefs by lazy { getSharedPreferences("keyboard_size", MODE_PRIVATE) }
    private val aiPrefs by lazy { getSharedPreferences(AiSettings.PREFS, MODE_PRIVATE) }
    private val translationPrefs by lazy {
        getSharedPreferences(TranslationSettings.PREFS, MODE_PRIVATE)
    }
    private val aiReplyPrefs by lazy {
        getSharedPreferences(AiReplySettings.PREFS, MODE_PRIVATE)
    }

    private lateinit var bridgeUrlField: EditText
    private lateinit var bridgeTokenField: EditText
    private lateinit var bridgeModelField: EditText
    private lateinit var aiCustomField: EditText

    private fun saveAiReplyFields() {
        if (!::bridgeUrlField.isInitialized) return
        // commit(), not apply(): the process can be killed right after onPause and
        // the pasted token must not be lost on the way to disk.
        aiReplyPrefs.edit()
            .putString(AiReplySettings.KEY_BRIDGE_URL, bridgeUrlField.text.toString())
            .putString(AiReplySettings.KEY_BRIDGE_TOKEN, bridgeTokenField.text.toString())
            .putString(AiReplySettings.KEY_MODEL, bridgeModelField.text.toString())
            .putString(AiReplySettings.KEY_CUSTOM, aiCustomField.text.toString())
            .commit()
    }

    override fun onPause() {
        saveAiReplyFields()
        super.onPause()
    }

    override fun onStop() {
        saveAiReplyFields()
        super.onStop()
    }

    private fun keyHeight(): Int = sizePrefs.getInt("key_height_dp", DEFAULT_HEIGHT).coerceIn(MIN_HEIGHT, MAX_HEIGHT)
    private fun keyWidth(): Int = sizePrefs.getInt("keyboard_width_pct", DEFAULT_WIDTH).coerceIn(70, 100)

    private fun themeStyle(index: Int) = when (index) {
        1 -> R.style.KeyboardTheme_Midnight
        2 -> R.style.KeyboardTheme_Sunset
        3 -> R.style.KeyboardTheme_Emerald
        4 -> R.style.KeyboardTheme_Sapphire
        5 -> R.style.KeyboardTheme_Ember
        else -> R.style.KeyboardTheme_Amoled
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(themeStyle(themePrefs.getInt("theme", 0)))
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        applySystemBars()
        applyWindowInsets()

        statusText = findViewById(R.id.statusText)

        findViewById<View>(R.id.btnMicPermission).setOnClickListener {
            if (hasMicPermission()) {
                Toast.makeText(this, R.string.permission_granted, Toast.LENGTH_SHORT).show()
            } else {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_RECORD_AUDIO)
            }
        }
        findViewById<View>(R.id.btnImeSettings).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        findViewById<View>(R.id.btnPicker).setOnClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        setupHapticSettings()
        setupSoundSettings()
        setupAiSettings()
        setupTranslationSettings()
        setupAiReplySettings()
        setupThemeButtons()
        setupSizeSettings()
        refreshStatus()
    }

    /**
     * Android 15+ forces edge-to-edge for apps targeting 35. Inset the root view so
     * the header starts below the status bar and lists clear the gesture/nav bar.
     */
    private fun applyWindowInsets() {
        val root = findViewById<View>(R.id.settingsRoot)
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(
                    insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom
                )
            }
            insets
        }
        root.requestApplyInsets()
    }

    private fun applySystemBars() {
        val attrs = theme.obtainStyledAttributes(intArrayOf(R.attr.kbdPanel, R.attr.kbdSurface))
        val panel = attrs.getColor(0, Color.BLACK)
        val surface = attrs.getColor(1, panel)
        attrs.recycle()
        window.statusBarColor = panel
        window.navigationBarColor = surface
        // Dark surface -> light status-bar icons.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.setSystemBarsAppearance(
                0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility =
                window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        }
    }

    private fun setupThemeButtons() {
        val selected = themePrefs.getInt("theme", 0)
        val buttons = arrayOf(
            findViewById<View>(R.id.btnThemeAmoled),
            findViewById<View>(R.id.btnThemeMidnight),
            findViewById<View>(R.id.btnThemeSunset),
            findViewById<View>(R.id.btnThemeEmerald),
            findViewById<View>(R.id.btnThemeSapphire),
            findViewById<View>(R.id.btnThemeEmber)
        )
        val checks = arrayOf(
            findViewById<View>(R.id.themeCheckAmoled),
            findViewById<View>(R.id.themeCheckMidnight),
            findViewById<View>(R.id.themeCheckSunset),
            findViewById<View>(R.id.themeCheckEmerald),
            findViewById<View>(R.id.themeCheckSapphire),
            findViewById<View>(R.id.themeCheckEmber)
        )
        buttons.forEachIndexed { index, button ->
            button.isSelected = index == selected
            checks[index].visibility = if (index == selected) View.VISIBLE else View.GONE
            button.setOnClickListener {
                if (themePrefs.getInt("theme", 0) != index) {
                    themePrefs.edit().putInt("theme", index).apply()
                    recreate()
                }
            }
        }
    }

    private fun setupHapticSettings() {
        val switch = findViewById<Switch>(R.id.switchHaptics)
        val seek = findViewById<SeekBar>(R.id.seekIntensity)
        val label = findViewById<TextView>(R.id.intensityLabel)

        switch.isChecked = hapticPrefs.getBoolean(HapticEngine.KEY_ENABLED, true)
        seek.progress = hapticPrefs.getInt(HapticEngine.KEY_INTENSITY, HapticEngine.DEFAULT_INTENSITY)

        fun updateLabel(progress: Int) {
            label.text = "Intensity: " + when (progress) {
                0 -> "Light"
                1 -> "Medium"
                else -> "Strong"
            }
        }
        updateLabel(seek.progress)

        switch.setOnCheckedChangeListener { _, on ->
            hapticPrefs.edit().putBoolean(HapticEngine.KEY_ENABLED, on).apply()
        }
        seek.setOnSeekBarChangeListener(seekListener { progress, fromUser ->
            if (fromUser) {
                hapticPrefs.edit().putInt(HapticEngine.KEY_INTENSITY, progress).apply()
                updateLabel(progress)
            }
        })
    }

    private fun setupSoundSettings() {
        val switch = findViewById<Switch>(R.id.switchKeySound)
        switch.isChecked = soundPrefs.getBoolean(KeySoundEngine.KEY_ENABLED, true)
        switch.setOnCheckedChangeListener { _, on ->
            soundPrefs.edit().putBoolean(KeySoundEngine.KEY_ENABLED, on).apply()
        }
    }

    private fun setupAiSettings() {
        val nextWord = findViewById<Switch>(R.id.switchNextWord)
        val autocorrect = findViewById<Switch>(R.id.switchAutocorrect)
        nextWord.isChecked = aiPrefs.getBoolean(
            AiSettings.KEY_NEXT_WORD, AiSettings.DEFAULT_NEXT_WORD
        )
        autocorrect.isChecked = aiPrefs.getBoolean(
            AiSettings.KEY_AUTOCORRECT, AiSettings.DEFAULT_AUTOCORRECT
        )
        nextWord.setOnCheckedChangeListener { _, on ->
            aiPrefs.edit().putBoolean(AiSettings.KEY_NEXT_WORD, on).apply()
        }
        autocorrect.setOnCheckedChangeListener { _, on ->
            aiPrefs.edit().putBoolean(AiSettings.KEY_AUTOCORRECT, on).apply()
        }
    }

    private fun setupTranslationSettings() {
        val switch = findViewById<Switch>(R.id.switchAutoInsert)
        switch.isChecked = translationPrefs.getBoolean(
            TranslationSettings.KEY_AUTO_INSERT,
            TranslationSettings.DEFAULT_AUTO_INSERT
        )
        switch.setOnCheckedChangeListener { _, on ->
            translationPrefs.edit()
                .putBoolean(TranslationSettings.KEY_AUTO_INSERT, on)
                .apply()
        }
    }

    private fun setupAiReplySettings() {
        val prefs = aiReplyPrefs

        val bridgeSwitch = findViewById<Switch>(R.id.switchBridgeEnabled)
        bridgeSwitch.isChecked = prefs.getBoolean(
            AiReplySettings.KEY_ENABLED, AiReplySettings.DEFAULT_ENABLED
        )
        bridgeSwitch.setOnCheckedChangeListener { _, on ->
            prefs.edit().putBoolean(AiReplySettings.KEY_ENABLED, on).apply()
        }

        findViewById<View>(R.id.btnAiAccessibility).setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(this, "Could not open accessibility settings", Toast.LENGTH_SHORT)
                    .show()
            }
        }

        bridgeUrlField = findViewById(R.id.editBridgeUrl)
        bridgeTokenField = findViewById(R.id.editBridgeToken)
        bridgeModelField = findViewById(R.id.editBridgeModel)
        aiCustomField = findViewById(R.id.editAiCustom)
        bridgeUrlField.setText(
            prefs.getString(AiReplySettings.KEY_BRIDGE_URL, AiReplySettings.DEFAULT_URL)
        )
        bridgeTokenField.setText(prefs.getString(AiReplySettings.KEY_BRIDGE_TOKEN, ""))
        bridgeModelField.setText(
            prefs.getString(AiReplySettings.KEY_MODEL, AiReplySettings.DEFAULT_MODEL)
        )
        aiCustomField.setText(
            prefs.getString(AiReplySettings.KEY_CUSTOM, AiReplySettings.DEFAULT_CUSTOM)
        )

        // Tapping from one field to the next saves here; leaving the screen while a
        // field still has focus is handled by onPause/onStop -> saveAiReplyFields().
        arrayOf(bridgeUrlField, bridgeTokenField, bridgeModelField, aiCustomField).forEach {
            field -> field.setOnFocusChangeListener { _, focused ->
                if (!focused) saveAiReplyFields()
            }
        }

        val testStatus = findViewById<TextView>(R.id.bridgeTestStatus)
        findViewById<View>(R.id.btnTestBridge).setOnClickListener { button ->
            // Read straight from the fields: focus may not have moved yet, so the
            // saved copy could be one edit behind.
            val base = bridgeUrlField.text.toString()
            val token = bridgeTokenField.text.toString()
            saveAiReplyFields()
            button.isEnabled = false
            testStatus.text = "Testing…"
            Thread {
                val result = try {
                    OpenCodeBridgeClient.check(base, token)
                } catch (e: Exception) {
                    "Error — ${e.message ?: e.javaClass.simpleName}"
                }
                runOnUiThread {
                    testStatus.text = result
                    button.isEnabled = true
                }
            }.start()
        }

        val style = findViewById<Spinner>(R.id.spinnerAiStyle)
        val labels = resources.getStringArray(R.array.ai_reply_styles).toList()
        val adapter = ArrayAdapter(
            ContextThemeWrapper(this, R.style.AppTheme),
            R.layout.spinner_item, labels
        )
        adapter.setDropDownViewResource(R.layout.spinner_dropdown_item)
        style.adapter = adapter
        style.setSelection(prefs.getInt(AiReplySettings.KEY_STYLE, AiReplySettings.DEFAULT_STYLE))
        style.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?, v: View?, position: Int, id: Long
            ) {
                prefs.edit().putInt(AiReplySettings.KEY_STYLE, position).apply()
            }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }
    }

    private fun setupSizeSettings() {
        val heightSeek = findViewById<SeekBar>(R.id.seekKeyHeight)
        val widthSeek = findViewById<SeekBar>(R.id.seekWidth)
        heightSeek.progress = keyHeight() - MIN_HEIGHT
        widthSeek.progress = keyWidth() - 70
        updateSizePreview()

        heightSeek.setOnSeekBarChangeListener(seekListener { progress, fromUser ->
            if (fromUser) {
                sizePrefs.edit().putInt("key_height_dp", progress + MIN_HEIGHT).apply()
                updateSizePreview()
            }
        })
        widthSeek.setOnSeekBarChangeListener(seekListener { progress, fromUser ->
            if (fromUser) {
                sizePrefs.edit().putInt("keyboard_width_pct", progress + 70).apply()
                updateSizePreview()
            }
        })
        findViewById<View>(R.id.btnResetSize).setOnClickListener {
            sizePrefs.edit()
                .putInt("key_height_dp", DEFAULT_HEIGHT)
                .putInt("keyboard_width_pct", DEFAULT_WIDTH)
                .apply()
            heightSeek.progress = DEFAULT_HEIGHT - MIN_HEIGHT
            widthSeek.progress = DEFAULT_WIDTH - 70
            updateSizePreview()
            Toast.makeText(this, "Keypad size reset", Toast.LENGTH_SHORT).show()
        }
    }

    private fun seekListener(onChange: (Int, Boolean) -> Unit) =
        object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) =
                onChange(progress, fromUser)
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        }

    /** Mirrors the saved key size in the preview strip as the sliders move. */
    private fun updateSizePreview() {
        val height = keyHeight()
        val width = keyWidth()
        findViewById<TextView>(R.id.keyHeightValue).text = "$height dp"
        findViewById<TextView>(R.id.widthValue).text = "$width%"

        val row = findViewById<View>(R.id.sizePreviewRow)
        row.layoutParams.height = (height * resources.displayMetrics.density).toInt()
        val side = (100 - width) / 2f
        setPreviewWeight(R.id.previewSpacerLeft, side)
        setPreviewWeight(R.id.previewKeys, width.toFloat())
        setPreviewWeight(R.id.previewSpacerRight, side)
        row.requestLayout()
    }

    private fun setPreviewWeight(id: Int, weight: Float) {
        (findViewById<View>(id).layoutParams as LinearLayout.LayoutParams).weight = weight
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_RECORD_AUDIO) refreshStatus()
    }

    private fun hasMicPermission(): Boolean =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun refreshStatus() {
        val mic = hasMicPermission()
        // Settings.Secure IME keys are unreadable for apps targeting 35 on Android 15+.
        // The public IMM list is the only reliable signal available here.
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val enabled = imm.enabledInputMethodList?.any { it.id.startsWith(packageName) } == true

        val pill = findViewById<TextView>(R.id.statusPill)
        when {
            enabled && mic -> {
                pill.text = "READY TO USE"
                pill.setTextColor(Color.parseColor("#86EFAC"))
            }
            !mic -> {
                pill.text = "MIC PERMISSION NEEDED"
                pill.setTextColor(Color.parseColor("#FCA5A5"))
            }
            enabled -> {
                pill.text = "SELECT THIS KEYBOARD"
                pill.setTextColor(Color.parseColor("#FDE68A"))
            }
            else -> {
                pill.text = "SETUP REQUIRED"
                pill.setTextColor(Color.parseColor("#FCA5A5"))
            }
        }

        statusText.text =
            "Microphone: ${if (mic) "granted" else "not granted"}\n" +
            "Keyboard: ${if (enabled) "enabled" else "not enabled yet"}\n\n" +
            "1. Grant microphone permission.\n" +
            "2. Enable this keyboard in Input Method Settings.\n" +
            "3. Select it with the picker, then open Termux and long-press the terminal to choose it."
    }
}
