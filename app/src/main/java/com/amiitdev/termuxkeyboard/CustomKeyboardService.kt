package com.amiitdev.termuxkeyboard

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.GridView
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import android.view.ContextThemeWrapper
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.Locale

/**
 * Native, dependency-free IME. One inflated XML view, instant startup.
 * The microphone is never gated on EditorInfo.inputType / imeOptions, so it keeps
 * working inside Termux (TYPE_NULL editors).
 */
class CustomKeyboardService : InputMethodService(), RecognitionListener {

    private var root: View? = null
    private var micButton: ImageButton? = null
    private var voiceStatus: TextView? = null

    // Word suggestions: optional strip above the keys, driven by SuggestionEngine.
    private lateinit var suggestionEngine: SuggestionEngine
    private var suggestionStrip: View? = null
    private val suggestionButtons = arrayOfNulls<Button>(3)
    private var suggestionWords = emptyList<String>()

    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    private var ctrlOn = false
    private var altOn = false
    private var shiftOn = false
    private var capsLock = false
    private var lastShiftTap = 0L

    private enum class Panel { NONE, EMOJI, TRANSLATE }

    private var numericMode = false
    private var panel = Panel.NONE
    /** true = the translator is showing a result; false = its text field is being typed into. */
    private var translateResultShown = false

    private lateinit var haptics: HapticEngine

    // On-device translation state
    private val translators = mutableMapOf<String, Translator>()
    private val languageCodes by lazy { resources.getStringArray(R.array.translation_codes) }
    private lateinit var translateInput: EditText
    private lateinit var translateResultView: TextView
    private lateinit var translateStatus: TextView
    private lateinit var sourceSpinner: android.widget.Spinner
    private lateinit var targetSpinner: android.widget.Spinner
    private var translatedResult = ""

    private val themePrefs by lazy { getSharedPreferences("keyboard_theme", Context.MODE_PRIVATE) }
    private var appliedTheme = -1
    private var appliedHeight = -1
    private var appliedWidth = -1
    private fun themeRes(): Int = when (themePrefs.getInt("theme", 0).coerceIn(0, 5)) {
        1 -> R.style.KeyboardTheme_Midnight
        2 -> R.style.KeyboardTheme_Sunset
        3 -> R.style.KeyboardTheme_Emerald
        4 -> R.style.KeyboardTheme_Sapphire
        5 -> R.style.KeyboardTheme_Ember
        else -> R.style.KeyboardTheme_Amoled
    }
    private val languageNames by lazy { resources.getStringArray(R.array.translation_languages) }
    private lateinit var translationLanguages: TextView

    private val handler = Handler(Looper.getMainLooper())
    private var deleteRepeater: Runnable? = null

    private val letterKeys = listOf(
        R.id.keyQ to "q", R.id.keyW to "w", R.id.keyE to "e", R.id.keyR to "r",
        R.id.keyT to "t", R.id.keyY to "y", R.id.keyU to "u", R.id.keyI to "i",
        R.id.keyO to "o", R.id.keyP to "p", R.id.keyA to "a", R.id.keyS to "s",
        R.id.keyD to "d", R.id.keyF to "f", R.id.keyG to "g", R.id.keyH to "h",
        R.id.keyJ to "j", R.id.keyK to "k", R.id.keyL to "l", R.id.keyZ to "z",
        R.id.keyX to "x", R.id.keyC to "c", R.id.keyV to "v", R.id.keyB to "b",
        R.id.keyN to "n", R.id.keyM to "m"
    )

    private val symbolKeys = listOf(
        R.id.keyComma to ",", R.id.keyPeriod to "."
    )

    private val numericKeys = listOf(
        R.id.keyN1 to "1", R.id.keyN2 to "2", R.id.keyN3 to "3", R.id.keyN4 to "4",
        R.id.keyN5 to "5", R.id.keyN6 to "6", R.id.keyN7 to "7", R.id.keyN8 to "8",
        R.id.keyN9 to "9", R.id.keyN0 to "0", R.id.keyNTilde to "~", R.id.keyNGrave to "`",
        R.id.keyNPipe to "|", R.id.keyNBraceL to "{", R.id.keyNBraceR to "}",
        R.id.keyNBracketL to "[", R.id.keyNBracketR to "]", R.id.keyNParenL to "(",
        R.id.keyNParenR to ")", R.id.keyNDollar to "$", R.id.keyNAt to "@",
        R.id.keyNHash to "#", R.id.keyNPercent to "%", R.id.keyNCaret to "^",
        R.id.keyNAmp to "&", R.id.keyNStar to "*", R.id.keyNMinus to "-",
        R.id.keyNUnder to "_", R.id.keyNPlus to "+", R.id.keyNEquals to "=",
        R.id.keyNBang to "!", R.id.keyNQuestion to "?", R.id.keyNColon to ":",
        R.id.keyNSemicolon to ";", R.id.keyNApos to "'", R.id.keyNQuote to "\"",
        R.id.keyNSlash to "/", R.id.keyNBackslash to "\\", R.id.keyNLess to "<",
        R.id.keyNGreater to ">"
    )

    private val emojiValues: List<String> by lazy { resources.getStringArray(R.array.emojis).toList() }
    private var emojiGrid: GridView? = null

    /** Keycodes used when CTRL/ALT/SHIFT require a real KeyEvent instead of commitText. */
    private val keyCodes = mapOf(
        "q" to KeyEvent.KEYCODE_Q, "w" to KeyEvent.KEYCODE_W, "e" to KeyEvent.KEYCODE_E,
        "r" to KeyEvent.KEYCODE_R, "t" to KeyEvent.KEYCODE_T, "y" to KeyEvent.KEYCODE_Y,
        "u" to KeyEvent.KEYCODE_U, "i" to KeyEvent.KEYCODE_I, "o" to KeyEvent.KEYCODE_O,
        "p" to KeyEvent.KEYCODE_P, "a" to KeyEvent.KEYCODE_A, "s" to KeyEvent.KEYCODE_S,
        "d" to KeyEvent.KEYCODE_D, "f" to KeyEvent.KEYCODE_F, "g" to KeyEvent.KEYCODE_G,
        "h" to KeyEvent.KEYCODE_H, "j" to KeyEvent.KEYCODE_J, "k" to KeyEvent.KEYCODE_K,
        "l" to KeyEvent.KEYCODE_L, "z" to KeyEvent.KEYCODE_Z, "x" to KeyEvent.KEYCODE_X,
        "c" to KeyEvent.KEYCODE_C, "v" to KeyEvent.KEYCODE_V, "b" to KeyEvent.KEYCODE_B,
        "n" to KeyEvent.KEYCODE_N, "m" to KeyEvent.KEYCODE_M,
        "1" to KeyEvent.KEYCODE_1, "2" to KeyEvent.KEYCODE_2, "3" to KeyEvent.KEYCODE_3,
        "4" to KeyEvent.KEYCODE_4, "5" to KeyEvent.KEYCODE_5, "6" to KeyEvent.KEYCODE_6,
        "7" to KeyEvent.KEYCODE_7, "8" to KeyEvent.KEYCODE_8, "9" to KeyEvent.KEYCODE_9,
        "0" to KeyEvent.KEYCODE_0,
        "," to KeyEvent.KEYCODE_COMMA, "." to KeyEvent.KEYCODE_PERIOD,
        "/" to KeyEvent.KEYCODE_SLASH, "\\" to KeyEvent.KEYCODE_BACKSLASH,
        "-" to KeyEvent.KEYCODE_MINUS, "@" to KeyEvent.KEYCODE_AT,
        ";" to KeyEvent.KEYCODE_SEMICOLON, "'" to KeyEvent.KEYCODE_APOSTROPHE,
        "=" to KeyEvent.KEYCODE_EQUALS, "*" to KeyEvent.KEYCODE_STAR,
        "+" to KeyEvent.KEYCODE_PLUS, "(" to KeyEvent.KEYCODE_LEFT_BRACKET,
        ")" to KeyEvent.KEYCODE_RIGHT_BRACKET, "{" to KeyEvent.KEYCODE_LEFT_BRACKET,
        "}" to KeyEvent.KEYCODE_RIGHT_BRACKET, "[" to KeyEvent.KEYCODE_LEFT_BRACKET,
        "]" to KeyEvent.KEYCODE_RIGHT_BRACKET, "~" to KeyEvent.KEYCODE_GRAVE,
        "`" to KeyEvent.KEYCODE_GRAVE, "#" to KeyEvent.KEYCODE_POUND
    )

    override fun onCreate() {
        super.onCreate()
        haptics = HapticEngine(this)
        suggestionEngine = SuggestionEngine(this)
        // Load the tiny n-gram model off the main thread so typing stays responsive.
        Thread { suggestionEngine.warmUp() }.start()
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).also {
                it.setRecognitionListener(this)
            }
        }
    }

    override fun onCreateInputView(): View {
        appliedTheme = themeRes()
        val themedContext = ContextThemeWrapper(this, appliedTheme)
        val view = LayoutInflater.from(themedContext).inflate(R.layout.keyboard_view, null)
        root = view
        micButton = view.findViewById<ImageButton>(R.id.keyMic)
        voiceStatus = view.findViewById(R.id.voiceStatus)
        bindKeys()
        setupEmojiGrid()
        setupTranslationViews()
        setupSuggestionStrip()
        applyKeyboardSize(view)
        applyMode()
        setMicTint()
        return view
    }

    /** Applies the Settings sliders to the keypad keys only; toolbar and action row stay fixed. */
    private fun applyKeyboardSize(view: View) {
        val prefs = getSharedPreferences("keyboard_size", Context.MODE_PRIVATE)
        val heightDp = prefs.getInt("key_height_dp", 52).coerceIn(40, 68)
        val widthPct = prefs.getInt("keyboard_width_pct", 100).coerceIn(70, 100)
        appliedHeight = heightDp
        appliedWidth = widthPct

        val density = resources.displayMetrics.density
        val heightPx = (heightDp * density).toInt()
        fun resizeAll(v: View) {
            if (v is Button) v.layoutParams.height = heightPx
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) resizeAll(v.getChildAt(i))
            }
        }
        val keypad = view.findViewById<View>(R.id.keypadArea)
        resizeAll(keypad)

        // Narrow only the keypad. The toolbar and the bottom action row stay full width.
        val side = (resources.displayMetrics.widthPixels * (100 - widthPct) / 200f).toInt()
        keypad.setPadding(side, keypad.paddingTop, side, keypad.paddingBottom)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val sizePrefs = getSharedPreferences("keyboard_size", Context.MODE_PRIVATE)
        val height = sizePrefs.getInt("key_height_dp", 52).coerceIn(40, 68)
        val width = sizePrefs.getInt("keyboard_width_pct", 100).coerceIn(70, 100)
        if (themeRes() != appliedTheme || height != appliedHeight || width != appliedWidth) {
            setInputView(onCreateInputView())
        }
        // TYPE_NULL (Termux) and imeOptions are deliberately ignored.
        micButton?.isEnabled = true
        micButton?.visibility = View.VISIBLE
        micButton?.isSelected = listening
        setMicTint()
        voiceStatus?.visibility = if (listening) View.VISIBLE else View.GONE
        scheduleSuggestionRefresh()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        stopDeleteRepeat()
        if (listening) {
            listening = false
            try {
                recognizer?.stopListening()
            } catch (_: Exception) {
            }
        }
        resetVoiceUi()
        suggestionWords = emptyList()
        updateSuggestionUi()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        stopDeleteRepeat()
        handler.removeCallbacksAndMessages(null)
        try {
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------ keys

    private fun btn(id: Int): Button = root!!.findViewById(id)

    private fun view(id: Int): View = root!!.findViewById(id)

    private fun bindKeys() {
        (letterKeys + symbolKeys + numericKeys).forEach { (id, ch) ->
            btn(id).setOnClickListener { typeText(ch) }
        }
        btn(R.id.keySpace).setOnClickListener { typeText(" ") }
        btn(R.id.keyShift).setOnClickListener { onShiftTap() }

        // Termux executes a command on a raw ENTER key event. While the translator's
        // field is being edited, the same key inserts a line break in that field.
        btn(R.id.keyEnter).setOnClickListener {
            haptics.tap(HapticEngine.Kind.STRONG)
            if (typingInTranslator()) insertIntoTranslator("\n")
            else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
        setupBackspace()

        // Utility toolbar.
        micButton?.setOnClickListener { toggleListening() }
        btn(R.id.toolGrid).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            showMoreMenu(it)
        }
        btn(R.id.toolMore).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            showMoreMenu(it)
        }
        btn(R.id.toolClipboard).setOnClickListener { pasteClipboard() }
        btn(R.id.toolEmoji).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            panel = if (panel == Panel.EMOJI) Panel.NONE else Panel.EMOJI
            applyMode()
        }
        btn(R.id.emojiClose).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            panel = Panel.NONE
            applyMode()
        }
        btn(R.id.toolGif).setOnClickListener { openUrl("https://giphy.com") }
        btn(R.id.toolTranslate).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            if (panel == Panel.TRANSLATE) {
                panel = Panel.NONE
            } else {
                panel = Panel.TRANSLATE
                translateResultShown = false
            }
            applyMode()
            if (panel == Panel.TRANSLATE) prefillTranslationInput()
        }
        btn(R.id.toolSettings).setOnClickListener { openSettings() }
        btn(R.id.keyNumeric).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            numericMode = !numericMode
            applyMode()
        }
        btn(R.id.keyDismiss).setOnClickListener { hideKeyboard() }

        bindTranslationButtons()
    }

    /** Scrollable emoji tray: selecting an emoji inserts it and keeps the tray open. */
    private fun setupEmojiGrid() {
        val grid = root!!.findViewById<GridView>(R.id.emojiGrid)
        emojiGrid = grid
        grid.adapter = object : BaseAdapter() {
            override fun getCount(): Int = emojiValues.size
            override fun getItem(position: Int): String = emojiValues[position]
            override fun getItemId(position: Int): Long = position.toLong()

            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val cell = (convertView as? TextView) ?: TextView(this@CustomKeyboardService).apply {
                    gravity = Gravity.CENTER
                    textSize = 26f
                    setTextColor(Color.WHITE)
                    setBackgroundResource(R.drawable.key_bg)
                }
                cell.text = emojiValues[position]
                return cell
            }
        }
        grid.onItemClickListener = AdapterView.OnItemClickListener { _, _, position, _ ->
            currentInputConnection?.commitText(emojiValues[position], 1)
        }
    }

    /** Three tappable word completions above the keys. No effect on other panels. */
    private fun setupSuggestionStrip() {
        suggestionStrip = root!!.findViewById(R.id.suggestionStrip)
        suggestionButtons[0] = root!!.findViewById(R.id.suggestion1)
        suggestionButtons[1] = root!!.findViewById(R.id.suggestion2)
        suggestionButtons[2] = root!!.findViewById(R.id.suggestion3)
        suggestionButtons.forEachIndexed { index, button ->
            button?.setOnClickListener {
                suggestionWords.getOrNull(index)?.let(::applySuggestion)
            }
        }
    }

    // ------------------------------------------------------- on-device translate

    private fun setupTranslationViews() {
        translateInput = root!!.findViewById(R.id.translateInput)
        translateResultView = root!!.findViewById(R.id.translateResult)
        translateStatus = root!!.findViewById(R.id.translateStatus)
        sourceSpinner = root!!.findViewById(R.id.spinnerSource)
        targetSpinner = root!!.findViewById(R.id.spinnerTarget)
        translationLanguages = root!!.findViewById(R.id.translationLanguages)

        val adapter = ArrayAdapter(
            ContextThemeWrapper(this, themeRes()),
            R.layout.spinner_item, languageNames
        )
        adapter.setDropDownViewResource(R.layout.spinner_dropdown_item)
        sourceSpinner.adapter = adapter
        targetSpinner.adapter = adapter
        sourceSpinner.setSelection(0) // English
        targetSpinner.setSelection(1) // Hindi
        updateLanguageLabel()

        val clearResult = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, v: View?, p: Int, id: Long) {
                translatedResult = ""
                translateResultView.text = ""
                updateLanguageLabel()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        sourceSpinner.onItemSelectedListener = clearResult
        targetSpinner.onItemSelectedListener = clearResult
    }

    private fun updateLanguageLabel() {
        val from = languageNames.getOrNull(sourceSpinner.selectedItemPosition).orEmpty()
        val to = languageNames.getOrNull(targetSpinner.selectedItemPosition).orEmpty()
        translationLanguages.text = "$from  \u2192  $to"
    }

    private fun bindTranslationButtons() {
        btn(R.id.translateClose).setOnClickListener { closeTranslator() }
        btn(R.id.translateCloseResult).setOnClickListener { closeTranslator() }
        btn(R.id.translateSwap).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            val from = sourceSpinner.selectedItemPosition
            sourceSpinner.setSelection(targetSpinner.selectedItemPosition)
            targetSpinner.setSelection(from)
        }
        btn(R.id.translatePaste).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .primaryClip?.getItemAt(0)?.text?.toString()
            if (clip.isNullOrEmpty()) {
                setTranslateStatus("Clipboard is empty")
            } else {
                translateInput.setText(clip)
                translateInput.setSelection(translateInput.text.length)
            }
        }
        btn(R.id.translateFromSelection).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            val selected = currentInputConnection?.getSelectedText(0)?.toString().orEmpty()
            if (selected.isEmpty()) {
                setTranslateStatus("No text selected in the app")
            } else {
                translateInput.setText(selected)
                translateInput.setSelection(translateInput.text.length)
            }
        }
        // The field is edited with the normal keys, so it needs its own delete key.
        btn(R.id.translateBackspace).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            deleteInTranslator()
        }
        btn(R.id.translateEdit).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            translateResultShown = false
            applyMode()
            translateInput.requestFocus()
            translateInput.setSelection(translateInput.text.length)
        }
        btn(R.id.translateGo).setOnClickListener {
            haptics.tap(HapticEngine.Kind.STRONG)
            translateNow()
        }
        btn(R.id.translateCopy).setOnClickListener {
            haptics.tap(HapticEngine.Kind.SPECIAL)
            copyTranslation()
        }
        btn(R.id.translateInsert).setOnClickListener {
            haptics.tap(HapticEngine.Kind.STRONG)
            insertTranslation()
        }
    }

    private fun closeTranslator() {
        haptics.tap(HapticEngine.Kind.SPECIAL)
        panel = Panel.NONE
        translateResultShown = false
        applyMode()
    }

    private fun prefillTranslationInput() {
        translateResultShown = false
        val selected = currentInputConnection?.getSelectedText(0)?.toString().orEmpty()
        if (selected.isNotEmpty()) {
            translateInput.setText(selected)
        } else {
            val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .primaryClip?.getItemAt(0)?.text?.toString()
            if (!clip.isNullOrEmpty()) translateInput.setText(clip)
        }
        translateInput.setSelection(translateInput.text.length)
        translateInput.requestFocus()
        setTranslateStatus("Type below, or paste / dictate, then tap TRANSLATE")
    }

    private fun setTranslateStatus(text: String) {
        translateStatus.text = text
        translateStatus.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    @Suppress("DEPRECATION")
    private fun translateNow() {
        val text = translateInput.text.toString().trim()
        if (text.isEmpty()) {
            setTranslateStatus("Enter some text first")
            return
        }
        val source = languageCodes.getOrNull(sourceSpinner.selectedItemPosition) ?: "en"
        val target = languageCodes.getOrNull(targetSpinner.selectedItemPosition) ?: "hi"
        if (source == target) {
            setTranslateStatus("Pick two different languages")
            return
        }

        translatedResult = ""
        translateResultView.text = ""
        val key = "$source-$target"
        val translator = translators.getOrPut(key) {
            Translation.getClient(
                TranslatorOptions.Builder()
                    .setSourceLanguage(source)
                    .setTargetLanguage(target)
                    .build()
            )
        }
        setTranslateStatus("Preparing on-device model\u2026")
        translator.downloadModelIfNeeded()
            .addOnSuccessListener {
                setTranslateStatus("Translating on device\u2026")
                translator.translate(text)
                    .addOnSuccessListener { result ->
                        translatedResult = result
                        translateResultView.text = result
                        translateResultShown = true
                        applyMode()
                        setTranslateStatus("Done \u2014 copy, insert or edit the text")
                    }
                    .addOnFailureListener { e ->
                        setTranslateStatus("Translation failed: ${e.message}")
                    }
            }
            .addOnFailureListener { e ->
                setTranslateStatus("Model download failed: ${e.message}")
            }
    }

    private fun copyTranslation() {
        if (translatedResult.isEmpty()) {
            setTranslateStatus("Nothing to copy yet")
            return
        }
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("translation", translatedResult))
        setTranslateStatus("Copied to clipboard")
    }

    private fun insertTranslation() {
        if (translatedResult.isEmpty()) {
            setTranslateStatus("Nothing to insert yet")
            return
        }
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        // Replace the current selection when there is one, otherwise insert at cursor.
        ic.commitText(translatedResult, if (selected.isEmpty()) 1 else selected.length)
        setTranslateStatus("Inserted into the app")
    }

    private fun typeText(base: String) {
        haptics.tap(HapticEngine.Kind.NORMAL)
        val text = if (shiftOn && base.length == 1 && base[0].isLetter()) {
            base.uppercase(Locale.ROOT)
        } else {
            base
        }
        // While the translator's field is open the same keys edit that field instead.
        if (typingInTranslator()) {
            insertIntoTranslator(text)
            if (shiftOn && !capsLock) setShift(false)
            return
        }
        val ic = currentInputConnection ?: return
        // A word ending on a separator is the one worth remembering.
        if (base.length == 1 && !base[0].isLetter()) learnCurrentWord(ic)
        val meta = metaState()
        val code = keyCodes[base]
        // SHIFT is applied by uppercasing the text above. Sending a shifted KeyEvent
        // for a symbol would transform it (e.g. "(" into "{"), so only CTRL/ALT
        // shortcuts need a real key event.
        if ((ctrlOn || altOn) && code != null) {
            sendMetaKey(ic, code, meta)
        } else {
            ic.commitText(text, 1)
        }
        // One-shot SHIFT releases after a letter; caps lock (double tap) stays on.
        if (shiftOn && !capsLock) setShift(false)
        scheduleSuggestionRefresh()
    }

    /** True while the translator's text field is the thing being typed into. */
    private fun typingInTranslator(): Boolean =
        panel == Panel.TRANSLATE && !translateResultShown

    private fun insertIntoTranslator(text: String) {
        val et = translateInput
        val start = minOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
        val end = maxOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
        et.text.replace(start, end, text)
        et.setSelection((start + text.length).coerceAtMost(et.text.length))
    }

    private fun deleteInTranslator() {
        val et = translateInput
        val start = minOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
        val end = maxOf(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
        if (start != end) {
            et.text.delete(start, end)
            et.setSelection(start.coerceAtMost(et.text.length))
        } else if (start > 0) {
            et.text.delete(start - 1, start)
            et.setSelection(start - 1)
        }
    }

    /** Single tap = one-shot SHIFT, double tap = caps lock for continuous capitals. */
    private fun onShiftTap() {
        haptics.tap(HapticEngine.Kind.SPECIAL)
        val now = SystemClock.uptimeMillis()
        if (now - lastShiftTap <= 350L) {
            capsLock = !capsLock
            shiftOn = capsLock
            lastShiftTap = 0L
            Toast.makeText(this,
                if (capsLock) "Caps lock on" else "Caps lock off", Toast.LENGTH_SHORT).show()
        } else {
            lastShiftTap = now
            if (capsLock) {
                capsLock = false
                shiftOn = false
            } else {
                shiftOn = !shiftOn
            }
        }
        updateShiftUi()
    }

    private fun setShift(on: Boolean) {
        shiftOn = on
        updateShiftUi()
    }

    private fun updateShiftUi() {
        btn(R.id.keyShift).isSelected = shiftOn || capsLock
        letterKeys.forEach { (id, ch) ->
            btn(id).text = if (shiftOn) ch.uppercase(Locale.ROOT) else ch
        }
    }

    private fun applyMode() {
        val typing = typingInTranslator()
        view(R.id.qwertySection).visibility = if (numericMode) View.GONE else View.VISIBLE
        view(R.id.numericSection).visibility = if (numericMode) View.VISIBLE else View.GONE
        // The keyboard stays on screen while the translator field is being typed into,
        // so the same keys (and DEL) work there. Result view / emoji tray replace it.
        view(R.id.keyboardContent).visibility =
            if (panel == Panel.NONE || typing) View.VISIBLE else View.GONE
        view(R.id.emojiPanel).visibility = if (panel == Panel.EMOJI) View.VISIBLE else View.GONE
        view(R.id.translationPanel).visibility =
            if (panel == Panel.TRANSLATE) View.VISIBLE else View.GONE
        view(R.id.translateTypingBlock).visibility = if (typing) View.VISIBLE else View.GONE
        view(R.id.translateResultBlock).visibility =
            if (panel == Panel.TRANSLATE && translateResultShown) View.VISIBLE else View.GONE

        btn(R.id.toolEmoji).isSelected = panel == Panel.EMOJI
        btn(R.id.toolTranslate).isSelected = panel == Panel.TRANSLATE
        btn(R.id.keyNumeric).apply {
            text = if (numericMode) "ABC" else "?123"
            isSelected = numericMode
        }
        updateSuggestionUi()
    }

    // ------------------------------------------------------------- suggestions

    private val suggestionRefresh = Runnable { refreshSuggestions() }

    /** Debounced because backspace repeats fire many times per second. */
    private fun scheduleSuggestionRefresh() {
        handler.removeCallbacks(suggestionRefresh)
        handler.postDelayed(suggestionRefresh, 40L)
    }

    private fun refreshSuggestions() {
        if (!suggestionEngine.enabled || panel != Panel.NONE || numericMode) {
            if (suggestionWords.isNotEmpty()) {
                suggestionWords = emptyList()
                updateSuggestionUi()
            }
            return
        }
        val ic = currentInputConnection
        val prefix = suggestionEngine.currentWord(ic)
        val contextWords = suggestionEngine.recentWords(ic)
        val words = suggestionEngine.suggestions(prefix, suggestionButtons.size, contextWords)
        if (words != suggestionWords) {
            suggestionWords = words
            suggestionButtons.forEachIndexed { index, button ->
                val word = words.getOrNull(index).orEmpty()
                button?.text = word
                button?.visibility = if (word.isEmpty()) View.GONE else View.VISIBLE
            }
            updateSuggestionUi()
        }
    }

    private fun updateSuggestionUi() {
        val show = suggestionEngine.enabled && suggestionWords.isNotEmpty() &&
            panel == Panel.NONE && !numericMode && !typingInTranslator()
        suggestionStrip?.visibility = if (show) View.VISIBLE else View.GONE
    }

    private fun learnCurrentWord(ic: InputConnection) {
        val word = suggestionEngine.currentWord(ic)
        if (word.length >= 2) suggestionEngine.learn(word, suggestionEngine.recentWords(ic))
    }

    /** Replaces the half-typed word with the picked completion, plus a space. */
    private fun applySuggestion(word: String) {
        haptics.tap(HapticEngine.Kind.NORMAL)
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        val contextWords = suggestionEngine.recentWords(ic)
        if (selected.isEmpty()) {
            val partial = suggestionEngine.currentWord(ic)
            if (partial.isNotEmpty()) ic.deleteSurroundingText(partial.length, 0)
            ic.commitText("$word ", 1)
        } else {
            ic.commitText(word, 1)
        }
        suggestionEngine.learn(word, contextWords)
        suggestionWords = emptyList()
        suggestionButtons.forEach {
            it?.text = ""
            it?.visibility = View.GONE
        }
        updateSuggestionUi()
    }

    private fun metaState(): Int {
        var meta = 0
        if (ctrlOn) meta = meta or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        if (altOn) meta = meta or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        if (shiftOn) meta = meta or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        return meta
    }

    private fun sendMetaKey(ic: InputConnection, code: Int, meta: Int) {
        val now = SystemClock.uptimeMillis()
        val flags = KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        val device = KeyCharacterMap.VIRTUAL_KEYBOARD
        ic.sendKeyEvent(
            KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta, device, 0, flags,
                InputDevice.SOURCE_KEYBOARD)
        )
        ic.sendKeyEvent(
            KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta, device, 0, flags,
                InputDevice.SOURCE_KEYBOARD)
        )
    }

    private fun setupBackspace() {
        // QWERTY hides its backspace in numeric mode, so the numeric panel has its own.
        // Both use the same tap-and-hold repeat logic.
        listOf(R.id.keyBackspace, R.id.keyNBackspace).forEach { id ->
            btn(id).setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        haptics.tap(HapticEngine.Kind.SPECIAL)
                        deleteOnce()
                        scheduleDeleteRepeat()
                        v.isPressed = true
                        true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        stopDeleteRepeat()
                        v.isPressed = false
                        true
                    }
                    else -> false
                }
            }
        }
    }

    private fun deleteOnce() {
        if (typingInTranslator()) {
            deleteInTranslator()
            return
        }
        val ic = currentInputConnection ?: return
        if (ctrlOn || altOn) {
            sendMetaKey(ic, KeyEvent.KEYCODE_DEL, metaState())
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
        scheduleSuggestionRefresh()
    }

    private fun scheduleDeleteRepeat() {
        stopDeleteRepeat()
        val repeater = object : Runnable {
            override fun run() {
                deleteOnce()
                handler.postDelayed(this, 65L)
            }
        }
        deleteRepeater = repeater
        handler.postDelayed(repeater, 380L)
    }

    private fun stopDeleteRepeat() {
        deleteRepeater?.let { handler.removeCallbacks(it) }
        deleteRepeater = null
    }

    // ------------------------------------------------------------- utilities

    private fun pasteClipboard() {
        haptics.tap(HapticEngine.Kind.SPECIAL)
        val clip = (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
        val text = clip?.getItemAt(0)?.text?.toString()
        if (text.isNullOrEmpty()) {
            Toast.makeText(this, R.string.clipboard_empty, Toast.LENGTH_SHORT).show()
        } else {
            currentInputConnection?.commitText(text, 1)
            Toast.makeText(this, R.string.clipboard_pasted, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot open: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openSettings() {
        startActivity(Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @SuppressLint("RestrictedApi")
    private fun showMoreMenu(anchor: View) {
        try {
            val ctx = ContextThemeWrapper(this, R.style.AppTheme)
            val popup = PopupMenu(ctx, anchor)
            popup.menu.add("Switch input method").setOnMenuItemClickListener {
                switchToNextIme()
                true
            }
            popup.menu.add("Keyboard settings").setOnMenuItemClickListener {
                openSettings()
                true
            }
            popup.menu.add(
                if (suggestionEngine.enabled) "Suggestions: On" else "Suggestions: Off"
            ).setOnMenuItemClickListener {
                suggestionEngine.setEnabled(!suggestionEngine.enabled)
                refreshSuggestions()
                true
            }
            popup.menu.add(
                if (suggestionEngine.nextWordEnabled) "AI predictions: On" else "AI predictions: Off"
            ).setOnMenuItemClickListener {
                suggestionEngine.nextWordEnabled = !suggestionEngine.nextWordEnabled
                refreshSuggestions()
                true
            }
            popup.show()
        } catch (e: Exception) {
            Toast.makeText(this, "Options unavailable: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun hideKeyboard() {
        try {
            val token = window?.window?.attributes?.token
            if (token != null) {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .hideSoftInputFromWindow(token, 0)
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot hide keyboard: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    @Suppress("DEPRECATION")
    private fun switchToNextIme() {
        try {
            val token = window?.window?.attributes?.token
            if (token == null) {
                Toast.makeText(this, "No input window token available", Toast.LENGTH_SHORT).show()
                return
            }
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            if (!imm.switchToNextInputMethod(token, false)) {
                Toast.makeText(this, "No other input method available", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot switch IME: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    // ------------------------------------------------------------------ voice

    private fun toggleListening() {
        haptics.tap(HapticEngine.Kind.STRONG)
        if (listening) stopListening() else startListening()
    }

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(this, R.string.mic_permission_needed, Toast.LENGTH_LONG).show()
            openSettings()
            return
        }
        val rec = recognizer
        if (rec == null || !SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, R.string.speech_unavailable, Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.speech_prompt))
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        listening = true
        micButton?.isSelected = true // red recording background
        setMicTint()               // red icon
        voiceStatus?.visibility = View.VISIBLE
        voiceStatus?.text = getString(R.string.listening)
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            resetVoiceUi()
            Toast.makeText(this, "Speech start failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun stopListening() {
        if (!listening) return
        listening = false
        try {
            recognizer?.stopListening()
        } catch (_: Exception) {
        }
        resetVoiceUi()
    }

    private fun setVoiceStatus(text: String) {
        voiceStatus?.visibility = View.VISIBLE
        voiceStatus?.text = text
    }

    private fun resetVoiceUi() {
        listening = false
        micButton?.isSelected = false
        setMicTint()
        voiceStatus?.text = ""
        voiceStatus?.visibility = View.GONE
    }

    private fun setMicTint() {
        val color = if (listening) Color.parseColor("#EF4444") else Color.WHITE
        micButton?.imageTintList = ColorStateList.valueOf(color)
    }

    // ----------------------------------------------------- RecognitionListener

    override fun onReadyForSpeech(params: Bundle?) {
        setVoiceStatus(getString(R.string.listening))
    }

    override fun onBeginningOfSpeech() {
        // MIC stays highlighted.
    }

    override fun onRmsChanged(rmsdB: Float) {
    }

    override fun onBufferReceived(buffer: ByteArray?) {
    }

    override fun onEndOfSpeech() {
        setVoiceStatus(getString(R.string.processing))
    }

    override fun onError(error: Int) {
        resetVoiceUi()
        Toast.makeText(this, speechError(error), Toast.LENGTH_SHORT).show()
    }

    override fun onResults(results: Bundle?) {
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val text = matches?.firstOrNull()?.trim().orEmpty()
        resetVoiceUi()
        if (text.isEmpty()) return
        if (panel == Panel.TRANSLATE) {
            // Voice dictation goes into the translator's own text field.
            val existing = translateInput.text.toString()
            translateInput.setText(if (existing.isEmpty()) text else "$existing $text")
        } else {
            currentInputConnection?.commitText(text, 1)
        }
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        matches?.firstOrNull()?.let { setVoiceStatus(it) }
    }

    override fun onEvent(eventType: Int, params: Bundle?) {
    }

    private fun speechError(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
        SpeechRecognizer.ERROR_CLIENT -> "Speech client error"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "RECORD_AUDIO permission missing"
        SpeechRecognizer.ERROR_NETWORK -> "Speech network error"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech network timeout"
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy"
        SpeechRecognizer.ERROR_SERVER -> "Speech server error"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected"
        else -> "Speech error $error"
    }
}
